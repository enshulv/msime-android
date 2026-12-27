#include "msime/learning/user_store.h"

#include "learning/line_format.h"
#include "learning/store_files.h"
#include "msime/utf8.h"

#include <algorithm>
#include <array>
#include <vector>

namespace msime {
namespace learning {

namespace {

struct StoredFile {
    const char *name;
    std::string content;
    ReadResult result = ReadResult::Missing;
    std::vector<std::string_view> lines = {};
    size_t skipped = 0;
    bool newer = false;

    bool present() const { return result == ReadResult::Ok; }
};

struct Header {
    std::string_view type;
    uint64_t sequence = 0;
    bool newer = false;
    bool older = false;
};

std::optional<Header> read_header(std::string_view line) {
    const auto content = verified(line);
    if (!content) return std::nullopt;
    const auto fields = split_on(*content, '\t');
    if (fields.size() < 4 || fields[0] != "H" || fields[1] != store_file::kMagic) return std::nullopt;
    const auto version = parse_number(fields[2]);
    if (!version) return std::nullopt;
    Header header{fields[3], 0, *version > UserStore::kFormatVersion, *version < UserStore::kFormatVersion};
    if (fields.size() > 4) header.sequence = static_cast<uint64_t>(parse_number(fields[4]).value_or(0));
    return header;
}

struct Snapshot {
    StoredFile *file = nullptr;
    uint64_t sequence = 0;
    bool complete = false;
    bool older = false;
};

void split(StoredFile &file) {
    if (file.content.empty()) return;
    file.lines = split_on(file.content, '\n');
    if (file.content.back() == '\n') file.lines.pop_back();
}

Snapshot examine(StoredFile &file) {
    Snapshot snapshot;
    if (file.lines.empty()) return snapshot;
    const auto header = read_header(file.lines.front());
    if (!header || header->type != "snapshot") return snapshot;
    snapshot.file = &file;
    snapshot.sequence = header->sequence;
    snapshot.older = header->older;
    file.newer = header->newer;
    const auto last = verified(file.lines.back());
    if (file.lines.size() < 2 || !last) return snapshot;
    const auto fields = split_on(*last, '\t');
    snapshot.complete = fields.size() == 2 && fields[0] == "E" &&
                        parse_number(fields[1]) == static_cast<int64_t>(file.lines.size() - 2);
    return snapshot;
}

Snapshot newest_complete(const std::array<Snapshot, 3> &candidates) {
    Snapshot chosen;
    for (const Snapshot &candidate : candidates) {
        if (!candidate.complete) continue;
        if (!chosen.file || candidate.sequence > chosen.sequence) chosen = candidate;
    }
    return chosen;
}

std::vector<Snapshot> supplements(const std::array<Snapshot, 2> &formal, const Snapshot &base) {
    std::vector<Snapshot> partial;
    for (const Snapshot &candidate : formal) {
        if (!candidate.file || candidate.complete) continue;
        if (!base.file || candidate.sequence > base.sequence) partial.push_back(candidate);
    }
    std::sort(partial.begin(), partial.end(),
              [](const Snapshot &a, const Snapshot &b) { return a.sequence < b.sequence; });
    return partial;
}

struct Replay {
    UserState &state;
    OlderWords older = {};
    bool has_older = false;

    void apply(const Record &record, bool from_older) {
        has_older = has_older || from_older;
        if (const auto *entry = std::get_if<EntryRecord>(&record)) {
            older.removed_since.erase(entry->id);
            older.taken_out.erase(entry->id);
            if (from_older) {
                older.overtaken.erase(entry->id);
            } else {
                keep_original(entry->id);
            }
            EntryRecord replayed = *entry;
            replayed.counted = from_older;
            state.apply(replayed);
            return;
        }
        if (const auto *deletion = std::get_if<DeleteRecord>(&record)) {
            forget(deletion->id, record, from_older);
        } else if (const auto *removal = std::get_if<RemoveRecord>(&record)) {
            forget(removal->id, record, from_older);
            if (!from_older) older.removed_since.insert(removal->id);
        }
        state.apply(record);
    }

    void keep_original(const EntryId &id) {
        const EntryRecord *before = state.entry(id);
        if (before && before->counted) older.overtaken.emplace(id, *before);
    }

    void forget(const EntryId &id, const Record &record, bool from_older) {
        if (from_older) {
            older.overtaken.erase(id);
            older.taken_out.erase(id);
            return;
        }
        keep_original(id);
        if (older.overtaken.count(id)) older.taken_out.insert_or_assign(id, record);
    }
};

void apply_snapshot(const Snapshot &snapshot, Replay &replay) {
    StoredFile &file = *snapshot.file;
    const size_t end = file.lines.size() - (snapshot.complete ? 1 : 0);
    for (size_t i = 1; i < end; ++i) {
        const auto content = verified(file.lines[i]);
        const auto record = content ? decode_record(*content) : std::nullopt;
        if (record) {
            replay.apply(*record, snapshot.older);
        } else {
            ++file.skipped;
        }
    }
}

struct JournalLine {
    uint64_t sequence = 0;
    std::vector<Record> records;
};

std::optional<JournalLine> read_journal_line(std::string_view line) {
    const auto content = verified(line);
    if (!content) return std::nullopt;
    const size_t tab = content->find('\t');
    if (tab == std::string_view::npos) return std::nullopt;
    const auto sequence = parse_number(content->substr(0, tab));
    if (!sequence || *sequence <= 0) return std::nullopt;
    JournalLine parsed{static_cast<uint64_t>(*sequence), {}};
    for (const std::string_view part : split_on(content->substr(tab + 1), kRecordSeparator)) {
        auto record = decode_record(part);
        if (!record) return std::nullopt;
        parsed.records.push_back(std::move(*record));
    }
    return parsed;
}

uint64_t apply_journal(StoredFile &file, uint64_t after, bool &in_older_lines, Replay &replay) {
    uint64_t highest = 0;
    for (const std::string_view line : file.lines) {
        if (line.empty()) continue;
        if (const auto header = read_header(line)) {
            file.newer = file.newer || header->newer;
            in_older_lines = header->older;
            continue;
        }
        auto parsed = read_journal_line(line);
        if (!parsed) {
            ++file.skipped;
            continue;
        }
        highest = std::max(highest, parsed->sequence);
        if (parsed->sequence <= after) continue;
        for (const Record &record : parsed->records) replay.apply(record, in_older_lines);
    }
    return highest;
}

bool keep_copy(Files &files, const std::string &directory, const std::string &name, std::string_view content) {
    const std::string folder = directory + '/' + store_file::kQuarantine;
    const std::string copy = folder + '/' + name + '.' + hex32(crc32(content));
    std::string existing;
    if (files.read(copy, existing) == ReadResult::Ok && existing == content) return true;
    files.make_directory(folder);
    return files.write(copy, content) && files.sync(copy);
}

void remove_orphan_seeds(Files &files, const std::string &directory, const UserState &state) {
    const std::string folder = directory + '/' + store_file::kSeeds;
    const std::string_view suffix = store_file::kSeedSuffix;
    for (const std::string &name : files.list(folder)) {
        if (name.size() < suffix.size()) continue;
        const SourceRecord *source = state.sources().find(name.substr(0, name.size() - suffix.size()));
        if (!source || source->status == SourceStatus::Deleted) files.remove(folder + '/' + name);
    }
}

Snapshot kept_snapshot(Files &files, const std::string &directory, StoredFile &kept) {
    const std::string folder = directory + '/' + store_file::kQuarantine;
    Snapshot best;
    std::string content;
    for (const std::string &name : files.list(folder)) {
        if (!starts_with(name, store_file::kSnapshot) && !starts_with(name, store_file::kPreviousSnapshot)) continue;
        StoredFile copy{store_file::kSnapshot, {}};
        if (files.read(folder + '/' + name, copy.content) != ReadResult::Ok) continue;
        split(copy);
        const Snapshot found = examine(copy);
        if (!found.complete || (best.file && found.sequence <= best.sequence)) continue;
        content = copy.content;
        best = found;
        best.file = &kept;
    }
    if (!best.file) return best;
    kept.content = std::move(content);
    split(kept);
    return best;
}

} // namespace

void UserStore::quarantine(const std::string &name, std::string_view content) {
    keep_copy(*files_, directory_, name, content);
}

void UserStore::load(const Upgrade &upgrade) {
    files_->make_directory(directory_);
    std::string marker;
    const ReadResult pending = files_->read(path(store_file::kClearPending), marker);
    if (pending == ReadResult::Failed) {
        report_.read_failed = true;
        return;
    }
    if (pending == ReadResult::Ok && !remove_stored()) {
        report_.clear_pending = true;
        return;
    }
    std::array<StoredFile, 5> stored{{{store_file::kSnapshot, {}},
                                      {store_file::kNewSnapshot, {}},
                                      {store_file::kPreviousSnapshot, {}},
                                      {store_file::kPreviousJournal, {}},
                                      {store_file::kJournal, {}}}};
    auto &[current, fresh, previous, previous_journal, journal] = stored;
    for (StoredFile &file : stored) {
        file.result = files_->read(path(file.name), file.content);
        if (file.result == ReadResult::Failed) report_.read_failed = true;
        if (file.present()) split(file);
    }
    if (report_.read_failed) return;

    const std::array<Snapshot, 3> candidates{examine(current), examine(fresh), examine(previous)};
    Snapshot chosen = newest_complete(candidates);
    StoredFile kept{store_file::kSnapshot, {}};
    const bool recovered = !chosen.file && (candidates[0].file || candidates[2].file);
    if (recovered) chosen = kept_snapshot(*files_, directory_, kept);
    Replay replay{state_};
    replay.has_older = chosen.older;
    bool in_older_lines = chosen.older;
    if (chosen.file) apply_snapshot(chosen, replay);
    uint64_t salvaged = 0;
    for (const Snapshot &partial : supplements({candidates[2], candidates[0]}, chosen)) {
        salvaged = partial.sequence;
        replay.has_older = replay.has_older || partial.older;
        apply_snapshot(partial, replay);
    }
    if (!current.lines.empty() && chosen.file != &current && !candidates[0].complete) {
        current.skipped += 1;
    }
    const uint64_t covered = chosen.file && !recovered ? chosen.sequence : 0;
    const uint64_t previous_highest = apply_journal(previous_journal, covered, in_older_lines, replay);
    const uint64_t current_highest = apply_journal(journal, covered, in_older_lines, replay);
    journal_header_outdated_ = in_older_lines;
    if (replay.has_older) report_.upgrade_pending = !(upgrade && upgrade(state_, replay.older));
    next_sequence_ = std::max({covered, salvaged, previous_highest, current_highest}) + 1;

    for (const StoredFile &file : stored) {
        report_.skipped_lines += file.skipped;
        report_.newer_format = report_.newer_format || file.newer;
    }
    for (const StoredFile &file : stored) {
        if (file.skipped > 0 || file.newer) keep_copy(*files_, directory_, file.name, file.content);
    }

    previous_journal_exists_ = previous_journal.present();
    previous_journal_sequence_ = previous_highest;
    journal_bytes_ = journal.content.size();
    journal_needs_newline_ = !journal.content.empty() && journal.content.back() != '\n';
    snapshot_intact_ = candidates[0].complete && current.skipped == 0;
    snapshot_sequence_ = snapshot_intact_ ? candidates[0].sequence : 0;
    if (read_only()) return;

    if (chosen.file == &fresh) {
        if (snapshot_intact_) files_->rename(path(current.name), path(previous.name));
        snapshot_intact_ = files_->rename(path(fresh.name), path(current.name)) && fresh.skipped == 0;
        snapshot_sequence_ = snapshot_intact_ ? chosen.sequence : 0;
    }
    if (report_.skipped_lines == 0) remove_orphan_seeds(*files_, directory_, state_);
    if (!replay.has_older || report_.upgrade_pending) return;

    bool persisted = true;
    for (const StoredFile &file : stored) {
        if (file.present()) persisted = keep_copy(*files_, directory_, file.name, file.content) && persisted;
    }
    if (persisted) {
        ++next_sequence_;
        persisted = compact();
    }
    report_.upgrade_pending = !persisted;
}

} // namespace learning
} // namespace msime
