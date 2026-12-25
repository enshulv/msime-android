#include "msime/learning/user_store.h"

#include "learning/line_format.h"
#include "learning/store_files.h"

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
};

std::optional<Header> read_header(std::string_view line) {
    const auto content = verified(line);
    if (!content) return std::nullopt;
    const auto fields = split_on(*content, '\t');
    if (fields.size() < 4 || fields[0] != "H" || fields[1] != store_file::kMagic) return std::nullopt;
    const auto version = parse_number(fields[2]);
    if (!version) return std::nullopt;
    Header header{fields[3], 0, *version > UserStore::kFormatVersion};
    if (fields.size() > 4) header.sequence = static_cast<uint64_t>(parse_number(fields[4]).value_or(0));
    return header;
}

struct Snapshot {
    StoredFile *file = nullptr;
    uint64_t sequence = 0;
    bool complete = false;
};

Snapshot examine(StoredFile &file) {
    Snapshot snapshot;
    if (file.lines.empty()) return snapshot;
    const auto header = read_header(file.lines.front());
    if (!header || header->type != "snapshot") return snapshot;
    snapshot.file = &file;
    snapshot.sequence = header->sequence;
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

void apply_snapshot(const Snapshot &snapshot, UserState &state) {
    StoredFile &file = *snapshot.file;
    const size_t end = file.lines.size() - (snapshot.complete ? 1 : 0);
    for (size_t i = 1; i < end; ++i) {
        const auto content = verified(file.lines[i]);
        const auto record = content ? decode_record(*content) : std::nullopt;
        if (record) {
            state.apply(*record);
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

uint64_t apply_journal(StoredFile &file, uint64_t after, UserState &state) {
    uint64_t highest = 0;
    for (const std::string_view line : file.lines) {
        if (line.empty()) continue;
        if (const auto header = read_header(line)) {
            file.newer = file.newer || header->newer;
            continue;
        }
        const auto parsed = read_journal_line(line);
        if (!parsed) {
            ++file.skipped;
            continue;
        }
        highest = std::max(highest, parsed->sequence);
        if (parsed->sequence <= after) continue;
        for (const Record &record : parsed->records) state.apply(record);
    }
    return highest;
}

void keep_copy(Files &files, const std::string &directory, const std::string &name, std::string_view content) {
    const std::string folder = directory + '/' + store_file::kQuarantine;
    const std::string copy = folder + '/' + name + '.' + hex32(crc32(content));
    std::string existing;
    if (files.read(copy, existing) == ReadResult::Ok && existing == content) return;
    files.make_directory(folder);
    files.write(copy, content);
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

} // namespace

void UserStore::quarantine(const std::string &name, std::string_view content) {
    keep_copy(*files_, directory_, name, content);
}

void UserStore::load() {
    files_->make_directory(directory_);
    std::array<StoredFile, 5> stored{{{store_file::kSnapshot, {}},
                                      {store_file::kNewSnapshot, {}},
                                      {store_file::kPreviousSnapshot, {}},
                                      {store_file::kPreviousJournal, {}},
                                      {store_file::kJournal, {}}}};
    auto &[current, fresh, previous, previous_journal, journal] = stored;
    for (StoredFile &file : stored) {
        file.result = files_->read(path(file.name), file.content);
        if (file.result == ReadResult::Failed) report_.read_failed = true;
        if (!file.present() || file.content.empty()) continue;
        file.lines = split_on(file.content, '\n');
        if (file.content.back() == '\n') file.lines.pop_back();
    }
    if (report_.read_failed) return;

    const std::array<Snapshot, 3> candidates{examine(current), examine(fresh), examine(previous)};
    const Snapshot chosen = newest_complete(candidates);
    if (chosen.file) apply_snapshot(chosen, state_);
    uint64_t salvaged = 0;
    for (const Snapshot &partial : supplements({candidates[2], candidates[0]}, chosen)) {
        apply_snapshot(partial, state_);
        salvaged = partial.sequence;
    }
    if (!current.lines.empty() && chosen.file != &current && !candidates[0].complete) {
        current.skipped += 1;
    }
    const uint64_t covered = chosen.file ? chosen.sequence : 0;
    const uint64_t previous_highest = apply_journal(previous_journal, covered, state_);
    const uint64_t current_highest = apply_journal(journal, covered, state_);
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
}

} // namespace learning
} // namespace msime
