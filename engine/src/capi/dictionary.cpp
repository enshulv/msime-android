#include "msime/capi/dictionary.h"
#include "capi/handle.h"
#include "learning/annotate.h"
#include "learning/latin_reading.h"
#include "learning/manage.h"
#include "msime/kana.h"
#include "msime/utf8.h"
#include "pipeline/learning_ops.h"

#include <algorithm>
#include <limits>
#include <map>

using namespace msime;
using namespace msime::learning;

namespace {

const Dictionary *shipped_table(const MsimeSession &session, DictionaryKind kind) {
    switch (kind) {
    case DictionaryKind::Pinyin: return &session.pinyin;
    case DictionaryKind::English: return &session.english;
    case DictionaryKind::Wubi86:
    case DictionaryKind::Wubi98:
    case DictionaryKind::WubiNewCentury: return &session.wubi;
    default: return nullptr;
    }
}

Builtin shipped(const MsimeSession &session) {
    Builtin builtin;
    builtin.each_with_prefix = [&session](DictionaryKind kind, const std::string &prefix,
                                          const std::function<void(const BuiltinEntry &)> &take) {
        const Dictionary *table = shipped_table(session, kind);
        if (!table) return;
        for (const WordItem &item : table->words_with_prefix(prefix)) take({item.key, item.value, item.weight});
    };
    builtin.at_key = [&session](DictionaryKind kind, const std::string &key) {
        std::vector<BuiltinEntry> out;
        const Dictionary *table = shipped_table(session, kind);
        if (!table) return out;
        for (const WordItem *item : table->lookup(key)) out.push_back({item->key, item->value, item->weight});
        return out;
    };
    return builtin;
}

int64_t now(const MsimeSession &session) {
    return pipeline::seconds_of(session.session.now());
}

const char *reply(MsimeSession &session, std::string text) {
    session.buffer = std::move(text);
    return session.buffer.c_str();
}

std::string outcome_line(EntryError error, size_t characters = 0, size_t syllables = 0) {
    return std::to_string(static_cast<int>(error)) + '\t' + std::to_string(characters) + '\t' +
           std::to_string(syllables);
}

EntryError latin_error(LatinError error) {
    switch (error) {
    case LatinError::None: return EntryError::None;
    case LatinError::BadWord: return EntryError::LettersWord;
    case LatinError::Mismatch: return EntryError::LettersReading;
    case LatinError::Ambiguous: return EntryError::LettersAmbiguous;
    case LatinError::NoReading: return EntryError::UnknownHan;
    }
    return EntryError::LettersReading;
}

PinyinReadings readings_in(const Dictionary &pinyin) {
    return [&pinyin](const std::string &text) {
        std::vector<std::pair<std::string, int64_t>> readings;
        for (const WordItem &item : pinyin.lookup_text(text)) readings.emplace_back(item.key, item.weight);
        return readings;
    };
}

WubiCodes codes_in(const Dictionary &wubi) {
    auto codes = std::make_shared<std::map<std::string, std::vector<std::string>>>();
    for (const WordItem &item : wubi.words_with_prefix("")) {
        if (utf8_char_count(item.value) == 1) (*codes)[item.value].push_back(item.key);
    }
    return [codes](const std::string &character) { return (*codes)[character]; };
}

struct Validated {
    EntryError error = EntryError::None;
    DictionaryKind kind = DictionaryKind::Pinyin;
    std::string key;
    size_t characters = 0;
    size_t syllables = 0;
};

LatinReading latin_reading(const Dictionary &pinyin, const std::string &word, const std::string &typed) {
    if (!typed.empty()) return read_latin_word(word, typed);
    const PinyinReadings readings = readings_in(pinyin);
    return annotate_latin_word(
        word, [&readings](const std::string &hanzi) { return annotate_pinyin(hanzi, readings).value_or(""); });
}

Validated validated(const Dictionary &pinyin, DictionaryKind kind, const std::string &word, const std::string &typed) {
    Validated result;
    result.kind = kind;
    if (word.empty() || !is_plain_text(word)) {
        result.error = EntryError::EmptyField;
        return result;
    }
    const bool lettered = std::any_of(word.begin(), word.end(), is_ascii_letter);
    if (kind == DictionaryKind::Latin || (kind == DictionaryKind::Pinyin && lettered)) {
        const LatinReading reading = latin_reading(pinyin, word, typed);
        result.kind = DictionaryKind::Latin;
        result.error = latin_error(reading.error);
        result.key = reading.stored;
    } else if (kind == DictionaryKind::Pinyin) {
        const PinyinReading reading = read_pinyin(word, typed);
        result.error = reading.error;
        result.key = reading.key;
        result.characters = reading.characters;
        result.syllables = reading.syllables;
    } else if (kind == DictionaryKind::English) {
        result.error = read_english_word(typed, result.key);
    } else if (kind == DictionaryKind::Japanese) {
        const auto reading = hiragana_reading(typed);
        result.error = reading ? EntryError::None : EntryError::JapaneseReading;
        result.key = reading.value_or("");
    } else {
        result.error = read_wubi_code(typed, result.key);
    }
    return result;
}

ImportTab tab_of(DictionaryKind kind) {
    if (kind == DictionaryKind::Pinyin) return ImportTab::Pinyin;
    if (kind == DictionaryKind::Japanese) return ImportTab::Japanese;
    if (kind == DictionaryKind::Latin) return ImportTab::Latin;
    return kind == DictionaryKind::English ? ImportTab::English : ImportTab::Wubi;
}

struct Batch {
    std::map<DictionaryKind, std::vector<WordDraft>> drafts;
    std::string failures;

    void fail(size_t line, EntryError error, const std::string &raw) {
        failures +=
            '\n' + std::to_string(line) + '\t' + std::to_string(static_cast<int>(error)) + '\t' + clipped_line(raw);
    }
};

Batch read_tabbed(const Dictionary &pinyin, DictionaryKind kind, const std::string &content) {
    Batch batch;
    const ImportFile file = parse_import(tab_of(kind), content);
    for (const ImportFailure &failure : file.failures) batch.fail(failure.line, failure.error, failure.raw);
    std::vector<std::optional<long long>> frequencies;
    for (const ImportRow &row : file.rows) {
        frequencies.emplace_back(row.weight ? std::optional<long long>(*row.weight) : std::nullopt);
    }
    const std::vector<int> ranked = ranked_weights(frequencies);
    for (size_t i = 0; i < file.rows.size(); ++i) {
        const ImportRow &row = file.rows[i];
        std::optional<int64_t> weight = row.weight;
        if (kind == DictionaryKind::Pinyin || kind == DictionaryKind::Latin) weight = ranked[i];
        if (kind == DictionaryKind::English && !weight) weight = 0;
        if (!row.letters) {
            batch.drafts[kind].push_back({row.key, row.word, weight});
            continue;
        }
        const LatinReading reading = latin_reading(pinyin, row.word, row.key);
        if (reading.error != LatinError::None) {
            batch.fail(row.line, latin_error(reading.error), row.raw);
            continue;
        }
        batch.drafts[DictionaryKind::Latin].push_back({reading.stored, row.word, weight});
    }
    return batch;
}

Batch read_plain_words(const MsimeSession &session, DictionaryKind kind, const std::string &content) {
    Batch batch;
    const bool coded = kind != DictionaryKind::Pinyin;
    const WubiCodes codes = coded ? codes_in(session.wubi) : WubiCodes{};
    const PinyinReadings readings = readings_in(session.pinyin);
    size_t number = 0;
    for (std::string &line : split(content, '\n')) {
        ++number;
        if (!line.empty() && line.back() == '\r') line.pop_back();
        if (line.empty()) continue;
        if (!is_han_only(line)) {
            batch.fail(number, EntryError::NotHanOnly, line);
            continue;
        }
        const auto key = coded ? compose_wubi(line, codes) : annotate_pinyin(line, readings);
        if (!key) {
            batch.fail(number, coded ? EntryError::WubiCodeMissing : EntryError::UnknownHan, line);
            continue;
        }
        batch.drafts[kind].push_back({*key, line, std::nullopt});
    }
    return batch;
}

std::string escaped_row(const QuickPhrase &row) {
    std::string line = export_phrase_line(row.code, row.text, row.weight);
    line.pop_back();
    return line;
}

} // namespace

extern "C" {

const char *msime_dictionary_browse(MsimeSession *session, int kind, const char *query, int offset, int limit) {
    if (!session || !query || offset < 0 || limit < 0) return "";
    const WordPage page = browse_words(session->data->words(), shipped(*session), static_cast<DictionaryKind>(kind),
                                       query, static_cast<size_t>(offset), static_cast<size_t>(limit));
    std::string out = std::to_string(static_cast<int>(page.rejection)) + '\t' + std::to_string(page.total);
    for (const WordRow &row : page.rows) {
        out += '\n' + std::to_string(static_cast<int>(row.kind)) + '\t' + row.key + '\t' + row.text + '\t' +
               std::to_string(row.weight);
    }
    return reply(*session, std::move(out));
}

const char *msime_dictionary_save(MsimeSession *session, int kind, const char *old_key, const char *old_text,
                                  const char *word, const char *typed, long long weight) {
    if (!session || !word || !typed) return "";
    if (weight > std::numeric_limits<int32_t>::max()) {
        return reply(*session, outcome_line(EntryError::WeightTooLarge));
    }
    const Validated entry = validated(session->pinyin, static_cast<DictionaryKind>(kind), word, typed);
    if (entry.error != EntryError::None) {
        return reply(*session, outcome_line(entry.error, entry.characters, entry.syllables));
    }
    const WordDraft draft{entry.key, word, weight < 0 ? std::nullopt : std::optional<int64_t>(weight)};
    UserDictionary &user = session->data->words();
    const EntryError error =
        old_key && old_text ? edit_entry(user, shipped(*session), {entry.kind, old_key, old_text}, draft, now(*session))
                            : add_entry(user, shipped(*session), entry.kind, draft, now(*session));
    session->session.refresh();
    return reply(*session, outcome_line(error));
}

int msime_dictionary_delete(MsimeSession *session, int kind, const char *key, const char *text) {
    if (!session || !key || !text) return static_cast<int>(EntryError::Missing);
    const EntryError error =
        delete_entry(session->data->words(), {static_cast<DictionaryKind>(kind), key, text}, now(*session));
    session->session.refresh();
    return static_cast<int>(error);
}

const char *msime_dictionary_export(MsimeSession *session, int kind) {
    if (!session) return "";
    std::string out;
    for (const WordRow &row :
         exported_words(session->data->words(), shipped(*session), static_cast<DictionaryKind>(kind))) {
        const bool english = row.kind == DictionaryKind::English;
        out += export_line(english ? row.key : row.text, english ? row.text : row.key, row.weight);
    }
    return reply(*session, std::move(out));
}

const char *msime_dictionary_import(MsimeSession *session, int kind, const char *content, int annotate) {
    if (!session || !content) return "";
    const DictionaryKind target = static_cast<DictionaryKind>(kind);
    Batch batch =
        annotate ? read_plain_words(*session, target, content) : read_tabbed(session->pinyin, target, content);
    ImportOutcome total;
    for (const auto &group : batch.drafts) {
        const ImportOutcome outcome =
            import_entries(session->data->words(), shipped(*session), group.first, group.second, now(*session));
        total.written = total.written && outcome.written;
        total.imported += outcome.imported;
        total.skipped += outcome.skipped;
    }
    session->session.refresh();
    return reply(*session, std::to_string(total.written ? 1 : 0) + '\t' + std::to_string(total.imported) + '\t' +
                               std::to_string(total.skipped) + batch.failures);
}

const char *msime_phrase_browse(MsimeSession *session, const char *query, int whole_code, int offset, int limit) {
    if (!session || !query || offset < 0 || limit < 0) return "";
    const PhrasePage page = browse_phrases(session->data->phrases(), query, whole_code != 0,
                                           static_cast<size_t>(offset), static_cast<size_t>(limit));
    std::string out = std::to_string(static_cast<int>(page.rejection)) + '\t' + std::to_string(page.total);
    for (const QuickPhrase &row : page.rows) out += '\n' + escaped_row(row);
    return reply(*session, std::move(out));
}

int msime_phrase_save(MsimeSession *session, const char *old_code, const char *old_text, const char *code,
                      const char *text, long long weight) {
    if (!session || !code || !text) return static_cast<int>(EntryError::Missing);
    if (weight < std::numeric_limits<int32_t>::min() || weight > std::numeric_limits<int32_t>::max()) {
        return static_cast<int>(EntryError::WeightTooLarge);
    }
    const PhraseBody phrase = read_phrase(code, text);
    if (phrase.error != EntryError::None) return static_cast<int>(phrase.error);
    std::optional<PhraseKey> old;
    if (old_code && old_text) old = PhraseKey{old_code, old_text};
    const EntryError error =
        save_phrase(session->data->phrases(), old, {phrase.code, phrase.text, weight}, now(*session));
    session->session.refresh();
    return static_cast<int>(error);
}

int msime_phrase_save_unweighted(MsimeSession *session, const char *old_code, const char *old_text, const char *code,
                                 const char *text) {
    return msime_phrase_save(session, old_code, old_text, code, text, QuickPhrases::kDefaultWeight);
}

int msime_phrase_delete(MsimeSession *session, const char *code, const char *text) {
    if (!session || !code || !text) return static_cast<int>(EntryError::Missing);
    const EntryError error = delete_phrase(session->data->phrases(), {code, text}, now(*session));
    session->session.refresh();
    return static_cast<int>(error);
}

const char *msime_phrase_export(MsimeSession *session) {
    if (!session) return "";
    std::string out;
    for (const QuickPhrase &row : session->data->phrases().phrases()) {
        out += export_phrase_line(row.code, row.text, row.weight);
    }
    return reply(*session, std::move(out));
}

const char *msime_phrase_import(MsimeSession *session, const char *content) {
    if (!session || !content) return "";
    const ImportFile file = parse_import(ImportTab::Phrases, content);
    std::vector<QuickPhrase> drafts;
    for (const ImportRow &row : file.rows) {
        drafts.push_back({row.key, row.word, row.weight.value_or(QuickPhrases::kDefaultWeight)});
    }
    const ImportOutcome outcome = import_phrases(session->data->phrases(), drafts, now(*session));
    Batch batch;
    for (const ImportFailure &failure : file.failures) batch.fail(failure.line, failure.error, failure.raw);
    session->session.refresh();
    return reply(*session, std::to_string(outcome.written ? 1 : 0) + '\t' + std::to_string(outcome.imported) + '\t' +
                               std::to_string(outcome.skipped) + batch.failures);
}

} // extern "C"
