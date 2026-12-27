#include "msime/capi/seeds.h"

#include "capi/handle.h"
#include "learning/seed_import.h"
#include "msime/providers/date_time.h"
#include "msime/resources/latin_words.h"
#include "msime/resources/packed_dictionary.h"
#include "msime/syllables.h"
#include "msime/utf8.h"
#include "pipeline/learning_ops.h"

#include <algorithm>
#include <atomic>
#include <limits>
#include <set>
#include <tuple>

using namespace msime;
using namespace msime::learning;

namespace {

constexpr int kDone = 1000;
constexpr int kReadingShare = 900;
constexpr size_t kProgressStride = 256;

enum class ImportStatus { Ready, Nothing, Cancelled, WriteFailed, Unreadable, TooMany };

using WordId = std::tuple<DictionaryKind, std::string, std::string>;

int64_t now() {
    return pipeline::seconds_of(local_now());
}

bool shipped(const Dictionary &pinyin, DictionaryKind kind, const std::string &key, const std::string &text) {
    if (kind == DictionaryKind::Latin) {
        const auto &words = latin_words();
        return std::any_of(words.begin(), words.end(),
                           [&](const LatinWord &word) { return word.text == text && join_key(word.units) == key; });
    }
    const std::vector<WordItem> words = pinyin.lookup_text(text);
    return std::any_of(words.begin(), words.end(), [&](const WordItem &word) { return word.key == key; });
}

std::vector<size_t> hidden(const UserDictionary &user, const SeedBlock &block) {
    std::vector<size_t> out;
    for (const DictionaryKind kind : {DictionaryKind::Pinyin, DictionaryKind::Latin}) {
        for (const UserWord *word : user.with_prefix(kind, "")) {
            if (!user.owns(kind, word->key, word->value)) continue;
            if (const auto at = block.index_of(kind, word->key, word->value)) out.push_back(*at);
        }
    }
    std::sort(out.begin(), out.end());
    return out;
}

void append_source(std::string &out, const UserDictionary &user, const SeedSource &source) {
    const auto block = user.seeds().block(source.id);
    const long long count = block ? static_cast<long long>(block->words().size() - hidden(user, *block).size()) : -1;
    if (!out.empty()) out += '\n';
    out += source.id + '\t' + (source.on ? '1' : '0') + '\t' + std::to_string(count) + '\t' + source.format + '\t' +
           source.name;
}

const char *reply(MsimeSession &session, std::string text) {
    session.buffer = std::move(text);
    return session.buffer.c_str();
}

std::string outcome_line(EntryError error, size_t characters = 0, size_t syllables = 0) {
    return std::to_string(static_cast<int>(error)) + '\t' + std::to_string(characters) + '\t' +
           std::to_string(syllables);
}

} // namespace

struct MsimeSeedImport {
    std::shared_ptr<UserData> data;
    std::string pinyin_path;
    std::string id;
    std::set<WordId> owned;
    std::set<WordId> ranked_by_use;
    std::vector<std::shared_ptr<const SeedBlock>> sources;
    std::vector<std::string> unread_sources;
    std::atomic<bool> cancelled{false};
    std::atomic<int> progress{0};
    std::shared_ptr<const SeedBlock> block;
    bool committed = false;
    std::string reply;

    SeedLookups lookups(const Dictionary &pinyin) const {
        SeedLookups lookups;
        lookups.readings = [&pinyin](const std::string &text) {
            std::vector<std::pair<std::string, int64_t>> readings;
            for (const WordItem &item : pinyin.lookup_text(text)) readings.emplace_back(item.key, item.weight);
            return readings;
        };
        lookups.taken = [this, &pinyin](DictionaryKind kind, const std::string &key, const std::string &text) {
            const bool held = std::any_of(sources.begin(), sources.end(),
                                          [&](const auto &source) { return source->contains(kind, key, text); });
            return owned.count({kind, key, text}) != 0 || (!held && ranked_by_use.count({kind, key, text}) != 0) ||
                   shipped(pinyin, kind, key, text);
        };
        return lookups;
    }

    const char *report(ImportStatus status, const SeedImportResult &result = {}) {
        reply = std::to_string(static_cast<int>(status)) + '\t' + std::to_string(result.words.size()) + '\t' +
                std::to_string(result.skipped) + '\t' + std::to_string(result.failed);
        for (const ImportFailure &failure : result.failures) {
            reply += '\n' + std::to_string(failure.line) + '\t' + std::to_string(static_cast<int>(failure.error)) +
                     '\t' + failure.raw;
        }
        return reply.c_str();
    }

    const char *store(SeedImport &import) {
        if (cancelled) return report(ImportStatus::Cancelled);
        SeedImportResult result = import.finish();
        if (result.words.empty()) {
            progress = kDone;
            return report(ImportStatus::Nothing, result);
        }
        if (over_the_cap(result.words.size())) return report(ImportStatus::TooMany);
        if (!data->write_seed_file(id, encode_seed_words(result.words))) return report(ImportStatus::WriteFailed);
        block = std::make_shared<const SeedBlock>(result.words);
        progress = kDone;
        return report(ImportStatus::Ready, result);
    }

    bool over_the_cap(size_t arriving) const {
        for (const auto &source : sources) arriving += source->words().size();
        return arriving > UserData::kMostSeedWords;
    }

    void read_sources() {
        for (const std::string &source : unread_sources) sources.push_back(data->read_seed_block(source));
        unread_sources.clear();
    }

    bool advance(size_t done, size_t total) {
        if (done % kProgressStride == 0) {
            progress = static_cast<int>(std::min(done, total) * kReadingShare / std::max<size_t>(total, 1));
        }
        return !cancelled;
    }
};

extern "C" {

const char *msime_seed_sources(MsimeSession *session) {
    if (!session) return "";
    UserDictionary &user = session->data->words();
    user.admit_seeds();
    session->data->load_seed_blocks();
    std::string out;
    for (const SeedSource &source : session->data->seed_sources()) {
        append_source(out, user, source);
    }
    return reply(*session, std::move(out));
}

const char *msime_seed_list(MsimeSession *session) {
    if (!session) return "";
    const UserDictionary &user = session->data->words();
    std::string out;
    for (const SeedSource &source : session->data->seed_sources()) append_source(out, user, source);
    return reply(*session, std::move(out));
}

const char *msime_seed_browse(MsimeSession *session, const char *source, int offset, int limit) {
    if (!session || !source || offset < 0 || limit < 0) return "";
    const auto block = session->data->seed_block(source);
    if (!block) return reply(*session, "0");
    const std::vector<SeedWord> &words = block->words();
    const std::vector<size_t> left_out = hidden(session->data->words(), *block);
    std::string out = std::to_string(words.size() - left_out.size());
    size_t at = static_cast<size_t>(offset);
    auto next = left_out.begin();
    for (; next != left_out.end() && *next <= at; ++next) ++at;
    for (int listed = 0; listed < limit && at < words.size(); ++at) {
        if (next != left_out.end() && *next == at) {
            ++next;
            continue;
        }
        const SeedWord &word = words[at];
        out += '\n' + std::to_string(static_cast<int>(word.kind)) + '\t' + word.key + '\t' + word.text + '\t' +
               std::to_string(word.weight);
        ++listed;
    }
    return reply(*session, std::move(out));
}

void msime_seed_release_switched_off(MsimeSession *session) {
    if (session) session->data->release_switched_off();
}

int msime_seed_switch(MsimeSession *session, const char *source, int on) {
    if (!session || !source) return 0;
    const bool switched = session->data->switch_seed_source(source, on != 0);
    session->session.refresh();
    return switched ? 1 : 0;
}

int msime_seed_pack_due(MsimeSession *session, const char *format) {
    return session && format && session->data->pack_due(format) ? 1 : 0;
}

int msime_seed_forget_pack(MsimeSession *session, const char *pack) {
    if (!session || !pack) return 0;
    const std::string prefix = "pack:" + std::string(pack) + ':';
    int retired = 0;
    for (const SeedSource &source : session->data->seed_sources()) {
        if (source.format.rfind(prefix, 0) != 0) continue;
        retired += session->data->retire_pack_source(
            source.id, [session](DictionaryKind kind, const std::string &key, const std::string &text) {
                return shipped(session->pinyin, kind, key, text);
            });
    }
    session->session.refresh();
    return retired;
}

int msime_seed_rename(MsimeSession *session, const char *source, const char *name) {
    if (!session || !source || !name) return 0;
    return session->data->rename_seed_source(source, name) ? 1 : 0;
}

int msime_seed_delete(MsimeSession *session, const char *source) {
    if (!session || !source) return 0;
    const bool deleted = session->data->delete_seed_source(
        source, [session](DictionaryKind kind, const std::string &key, const std::string &text) {
            return shipped(session->pinyin, kind, key, text);
        });
    session->session.refresh();
    return deleted ? 1 : 0;
}

const char *msime_seed_save(MsimeSession *session, const char *source, const char *old_key, const char *old_text,
                            const char *word, const char *typed, long long weight) {
    if (!session || !source || !old_key || !old_text || !word || !typed) return "";
    const auto block = session->data->seed_block(source);
    UserDictionary &user = session->data->words();
    const std::string text = word;
    const SeedWord *old = nullptr;
    if (block && !user.owns(DictionaryKind::Pinyin, old_key, old_text)) {
        if (const auto at = block->index_of(DictionaryKind::Pinyin, old_key, old_text)) old = &block->words()[*at];
    }
    const auto sources = session->data->seed_sources();
    const bool on = std::any_of(sources.begin(), sources.end(),
                                [&](const SeedSource &each) { return each.id == source && each.on; });
    if (!old || !on || std::any_of(text.begin(), text.end(), is_ascii_letter)) {
        return reply(*session, outcome_line(EntryError::ReadOnly));
    }
    if (text.empty() || !is_plain_text(text)) return reply(*session, outcome_line(EntryError::EmptyField));
    const PinyinReading reading = read_pinyin(text, typed);
    if (reading.error != EntryError::None) {
        return reply(*session, outcome_line(reading.error, reading.characters, reading.syllables));
    }
    if (weight > std::numeric_limits<int32_t>::max()) {
        return reply(*session, outcome_line(EntryError::WeightTooLarge));
    }
    const EntryId before{DictionaryKind::Pinyin, old->key, old->text};
    const EntryId after{DictionaryKind::Pinyin, reading.key, text};
    const int64_t chosen = (weight < 0 ? old->weight : weight) * kWeightUnit;
    std::vector<Record> records;
    if (after.key == before.key && after.text == before.text) {
        records.emplace_back(EntryRecord{after, chosen, 0, Origin::Edited, now()});
    } else {
        const UserWord *taken = user.find(after.kind, after.key, after.text);
        const bool exists = taken && !taken->deleted && taken->origin != Origin::Learned;
        if (exists || shipped(session->pinyin, after.kind, after.key, after.text)) {
            return reply(*session, outcome_line(EntryError::ChangedExists));
        }
        records.emplace_back(DeleteRecord{before, now()});
        records.emplace_back(EntryRecord{after, chosen, 0, Origin::Added, now()});
    }
    const bool stored = user.commit(records);
    user.save();
    session->session.refresh();
    return reply(*session, outcome_line(stored ? EntryError::None : EntryError::WriteFailed));
}

MsimeSeedImport *msime_seed_import_begin(MsimeSession *session) {
    if (!session) return nullptr;
    auto *job = new MsimeSeedImport;
    job->data = session->data;
    job->pinyin_path = session->dictionary_directory + "/pinyin.msd";
    job->id = job->data->new_seed_id(now());
    const UserDictionary &user = job->data->words();
    for (const DictionaryKind kind : {DictionaryKind::Pinyin, DictionaryKind::Latin}) {
        for (const UserWord *word : user.with_prefix(kind, "")) {
            auto &set = user.owns(kind, word->key, word->value) ? job->owned : job->ranked_by_use;
            set.insert({kind, word->key, word->value});
        }
    }
    for (const SeedSource &source : job->data->seed_sources()) {
        if (auto block = user.seeds().block(source.id)) {
            job->sources.push_back(std::move(block));
        } else {
            job->unread_sources.push_back(source.id);
        }
    }
    return job;
}

const char *msime_seed_import_text(MsimeSeedImport *job, const char *content) {
    if (!job || !content) return "";
    if (job->cancelled) return job->report(ImportStatus::Cancelled);
    Dictionary pinyin;
    if (!pinyin.load(job->pinyin_path)) return job->report(ImportStatus::Unreadable);
    job->read_sources();
    const std::string_view text = content;
    const size_t lines = static_cast<size_t>(std::count(text.begin(), text.end(), '\n')) + 1;
    SeedImport import(job->lookups(pinyin));
    read_seed(text, [&](const ImportRow &row, EntryError error) {
        if (error == EntryError::None) {
            import.add(row);
        } else {
            import.reject(row.line, row.raw, error);
        }
        return job->advance(row.line, lines) && !job->over_the_cap(import.accepted());
    });
    return job->store(import);
}

const char *msime_seed_import_pack(MsimeSeedImport *job, const char *path) {
    if (!job || !path) return "";
    Dictionary pinyin;
    resources::PackedDictionary pack;
    if (!pinyin.load(job->pinyin_path) || pack.open(path) != resources::OpenResult::kOk) {
        return job->report(ImportStatus::Unreadable);
    }
    job->read_sources();
    const std::vector<resources::PackedEntry> entries = pack.lookup_prefix("", pack.size());
    SeedImport import(job->lookups(pinyin));
    size_t line = 0;
    for (const resources::PackedEntry &entry : entries) {
        const bool letters = std::any_of(entry.text.begin(), entry.text.end(), is_ascii_letter);
        import.add({++line, entry.text, entry.text, entry.code, entry.weight, letters});
        if (!job->advance(line, entries.size()) || job->over_the_cap(import.accepted())) break;
    }
    return job->store(import);
}

int msime_seed_import_progress(const MsimeSeedImport *job) {
    return job ? job->progress.load() : 0;
}

void msime_seed_import_cancel(MsimeSeedImport *job) {
    if (job) job->cancelled = true;
}

int msime_seed_import_commit(MsimeSeedImport *job, const char *name, const char *format) {
    if (!job || !name || !format || !job->block || job->committed || job->cancelled) return 0;
    job->committed = job->data->add_seed_source(job->id, name, format, job->block, now());
    return job->committed ? 1 : 0;
}

void msime_seed_import_free(MsimeSeedImport *job) {
    if (!job) return;
    if (job->block && !job->committed) job->data->drop_seed_file(job->id);
    delete job;
}

} // extern "C"
