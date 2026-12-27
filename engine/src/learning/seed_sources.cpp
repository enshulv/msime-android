#include "msime/learning/user_data.h"

#include "learning/store_files.h"
#include "learning/user_journal.h"
#include "msime/utf8.h"

#include <algorithm>

namespace msime {
namespace learning {

namespace {

constexpr const char *kPartialSuffix = ".tmp";
constexpr const char *kPackFormat = "pack:";
constexpr const char *kGoneFormat = "gone-";

std::string pack_of(const std::string &format) {
    if (format.rfind(kPackFormat, 0) != 0) return {};
    return format.substr(0, format.rfind(':') + 1);
}

bool valid_name(const std::string &name) {
    return !name.empty() && is_plain_text(name) && utf8_char_count(name) <= UserData::kLongestSourceName;
}

} // namespace

std::string UserData::seed_path(const std::string &id) const {
    return directory_ + '/' + store_file::kSeeds + '/' + id + store_file::kSeedSuffix;
}

std::string UserData::seed_index_path(const std::string &id) const {
    return directory_ + '/' + store_file::kSeeds + '/' + id + store_file::kSeedIndexSuffix;
}

const SourceRecord *UserData::live_source(const std::string &id) const {
    if (!journal_) return nullptr;
    const SourceRecord *source = journal_->state().sources().find(id);
    return source && source->status != SourceStatus::Deleted ? source : nullptr;
}

std::vector<SeedSource> UserData::seed_sources() const {
    std::vector<SeedSource> sources;
    if (!journal_) return sources;
    for (const auto &item : journal_->state().sources()) {
        const SourceRecord &record = item.second;
        if (record.status == SourceStatus::Deleted) continue;
        sources.push_back({record.id, record.name, record.format, record.status == SourceStatus::On, record.created});
    }
    std::stable_sort(sources.begin(), sources.end(),
                     [](const SeedSource &a, const SeedSource &b) { return a.created < b.created; });
    return sources;
}

std::shared_ptr<const SeedBlock> UserData::read_seed_block(const std::string &id) const {
    std::string content;
    if (files_->read(seed_path(id), content) != ReadResult::Ok) content.clear();
    return std::make_shared<const SeedBlock>(decode_seed_words(content));
}

std::shared_ptr<const SeedBlock> UserData::seed_block(const std::string &id) {
    words_.await_seeds();
    const SourceRecord *source = live_source(id);
    if (!source) return nullptr;
    if (auto loaded = words_.seeds().block(id)) return loaded;
    auto block = read_seed_block(id);
    const bool on = source->status == SourceStatus::On;
    words_.restock([&](SeedShelf &shelf) { shelf.put(id, block, on); });
    return block;
}

void UserData::load_seed_blocks() {
    words_.keep_switched_off(true);
    load_in_background(false);
}

void UserData::release_switched_off() {
    words_.keep_switched_off(false);
    words_.admit_seeds();
    std::vector<std::shared_ptr<const SeedBlock>> released;
    words_.restock([&](SeedShelf &shelf) {
        for (const SeedSource &source : seed_sources()) {
            if (source.on) continue;
            if (auto unshelved = shelf.block(source.id)) released.push_back(std::move(unshelved));
            shelf.remove(source.id);
        }
    });
    release_in_background(std::move(released));
}

void UserData::load_in_background(bool switched_on_only) {
    if (words_.seeds_arriving()) return;
    std::vector<std::string> wanted;
    for (const SeedSource &source : seed_sources()) {
        if ((source.on || !switched_on_only) && !words_.seeds().block(source.id)) wanted.push_back(source.id);
    }
    if (wanted.empty()) return;
    UserDictionary::ArrivingMarks marks;
    std::vector<std::string> unmarked;
    for (const std::string &id : wanted) {
        const SourceRecord *source = live_source(id);
        if (!source || source->status != SourceStatus::On) continue;
        std::string content;
        std::optional<SeedMarks> read;
        if (files_->read(seed_index_path(id), content) == ReadResult::Ok) read = decode_seed_marks(content);
        if (read) {
            marks.emplace_back(id, std::move(*read));
        } else {
            unmarked.push_back(id);
        }
    }
    words_.expect_seeds(std::async(std::launch::async,
                                   [this, wanted = std::move(wanted)] {
                                       UserDictionary::ArrivingSeeds loaded;
                                       for (const std::string &id : wanted)
                                           loaded.emplace_back(id, read_seed_block(id));
                                       return loaded;
                                   }),
                        std::move(marks));
    if (unmarked.empty()) return;
    words_.await_seeds();
    for (const std::string &id : unmarked) rewrite_seed_index(id);
}

void UserData::rewrite_seed_index(const std::string &id) const {
    const auto block = words_.seeds().block(id);
    if (!can_store_seeds() || !block || block->words().empty()) return;
    write_whole(seed_index_path(id), encode_seed_marks(block->words()));
}

bool UserData::pack_due(const std::string &format) const {
    const std::string pack = pack_of(format);
    if (!journal_ || pack.empty()) return false;
    for (const auto &item : journal_->state().sources()) {
        const SourceRecord &source = item.second;
        const bool deleted = source.status == SourceStatus::Deleted;
        if (!deleted && source.format == format) return false;
        if (deleted && source.format.rfind(pack, 0) == 0) return false;
    }
    return true;
}

void UserData::stock_seeds() {
    words_.expect_seeds({}, {});
    words_.restock([](SeedShelf &shelf) { shelf.clear(); });
    for (const SeedSource &source : seed_sources()) {
        if (source.on) seed_block(source.id);
    }
}

bool UserData::can_store_seeds() const {
    return journal_ && !journal_->store().read_only();
}

std::string UserData::new_seed_id(int64_t now) {
    std::string id;
    std::string existing;
    do {
        id = "seed-" + std::to_string(now) + '-' + std::to_string(++issued_seed_ids_);
    } while (journal_ &&
             (journal_->state().sources().find(id) || files_->read(seed_path(id), existing) != ReadResult::Missing));
    return id;
}

bool UserData::write_seed_file(const std::string &id, const std::string &content) const {
    if (!can_store_seeds()) return false;
    files_->make_directory(directory_ + '/' + store_file::kSeeds);
    return write_whole(seed_path(id), content) &&
           write_whole(seed_index_path(id), encode_seed_marks(decode_seed_words(content)));
}

bool UserData::write_whole(const std::string &path, const std::string &content) const {
    const std::string partial = path + kPartialSuffix;
    if (files_->write(partial, content) && files_->sync(partial) && files_->rename(partial, path)) return true;
    files_->remove(partial);
    return false;
}

void UserData::release_in_background(std::vector<std::shared_ptr<const SeedBlock>> blocks) {
    if (blocks.empty()) return;
    releasing_ = std::async(std::launch::async, [blocks = std::move(blocks)]() mutable { blocks.clear(); });
}

void UserData::drop_seed_file(const std::string &id) const {
    files_->remove(seed_path(id));
    files_->remove(seed_index_path(id));
}

bool UserData::add_seed_source(const std::string &id, const std::string &name, const std::string &format,
                               std::shared_ptr<const SeedBlock> block, int64_t now) {
    if (!can_store_seeds() || !valid_name(name) || !block) return false;
    const std::vector<std::string> files = files_->list(directory_ + '/' + store_file::kSeeds);
    if (std::find(files.begin(), files.end(), id + store_file::kSeedSuffix) == files.end()) return false;
    std::vector<Record> records;
    std::vector<std::string> replaced;
    bool on = false;
    const std::string pack = pack_of(format);
    for (const SeedSource &other : seed_sources()) {
        if (pack.empty() || other.format.rfind(pack, 0) != 0) continue;
        SourceRecord old = *live_source(other.id);
        old.status = SourceStatus::Deleted;
        old.format = kGoneFormat + old.format;
        records.emplace_back(std::move(old));
        replaced.push_back(other.id);
        on = on || other.on;
    }
    on = on || replaced.empty();
    SourceRecord record{id, name, format, on ? SourceStatus::On : SourceStatus::Off, now};
    records.emplace_back(std::move(record));
    if (!words_.commit(records, UnsavedChange::Discard)) return false;
    std::vector<std::shared_ptr<const SeedBlock>> released;
    words_.restock([&](SeedShelf &shelf) {
        for (const std::string &old : replaced) {
            if (auto unshelved = shelf.block(old)) released.push_back(std::move(unshelved));
            shelf.remove(old);
        }
        shelf.put(id, std::move(block), on);
    });
    release_in_background(std::move(released));
    if (!replaced.empty() && journal_->store().sync()) {
        for (const std::string &old : replaced) drop_seed_file(old);
    }
    journal_->flush_soon();
    return true;
}

bool UserData::switch_seed_source(const std::string &id, bool on) {
    const SourceRecord *source = live_source(id);
    if (!source || !can_store_seeds()) return false;
    SourceRecord changed = *source;
    changed.status = on ? SourceStatus::On : SourceStatus::Off;
    if (on && !seed_block(id)) return false;
    if (!words_.commit({changed}, UnsavedChange::Discard)) return false;
    words_.restock([&](SeedShelf &shelf) { shelf.switch_to(id, on); });
    journal_->flush_soon();
    return true;
}

bool UserData::rename_seed_source(const std::string &id, const std::string &name) {
    const SourceRecord *source = live_source(id);
    if (!source || !can_store_seeds() || !valid_name(name)) return false;
    SourceRecord changed = *source;
    changed.name = name;
    const bool stored = words_.commit({changed}, UnsavedChange::Discard);
    journal_->flush_soon();
    return stored;
}

bool UserData::delete_seed_source(
    const std::string &id,
    const std::function<bool(DictionaryKind, const std::string &key, const std::string &text)> &shipped) {
    const SourceRecord *source = live_source(id);
    return source && drop_source(*source, shipped);
}

bool UserData::retire_pack_source(
    const std::string &id,
    const std::function<bool(DictionaryKind, const std::string &key, const std::string &text)> &shipped) {
    const SourceRecord *source = live_source(id);
    if (!source || pack_of(source->format).empty()) return false;
    SourceRecord retired = *source;
    retired.format = kGoneFormat + retired.format;
    return drop_source(retired, shipped);
}

bool UserData::drop_source(
    const SourceRecord &source,
    const std::function<bool(DictionaryKind, const std::string &key, const std::string &text)> &shipped) {
    if (!can_store_seeds()) return false;
    SourceRecord changed = source;
    changed.status = SourceStatus::Deleted;
    const std::string id = changed.id;
    std::vector<std::shared_ptr<const SeedBlock>> others;
    for (const SeedSource &other : seed_sources()) {
        if (other.id == id) continue;
        if (auto block = seed_block(other.id)) others.push_back(std::move(block));
    }
    std::vector<Record> records{changed};
    if (const auto block = seed_block(id)) {
        for (const EntryId &used : words_.used_ids()) {
            if (!block->contains(used.kind, used.key, used.text) || words_.owns(used.kind, used.key, used.text))
                continue;
            const bool held = std::any_of(others.begin(), others.end(), [&](const auto &other) {
                return other->contains(used.kind, used.key, used.text);
            });
            if (held || shipped(used.kind, used.key, used.text)) continue;
            records.emplace_back(RemoveRecord{used});
        }
    }
    const bool stored = words_.commit(records, UnsavedChange::Discard);
    if (stored) {
        std::vector<std::shared_ptr<const SeedBlock>> released;
        words_.restock([&](SeedShelf &shelf) {
            if (auto unshelved = shelf.block(id)) released.push_back(std::move(unshelved));
            shelf.remove(id);
        });
        release_in_background(std::move(released));
    }
    if (!words_.keeps_switched_off()) release_switched_off();
    if (stored && journal_->store().sync()) drop_seed_file(id);
    return stored;
}

} // namespace learning
} // namespace msime
