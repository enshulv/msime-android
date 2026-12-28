#include "composition/composition.h"
#include "schemes/grid_segmentation.h"
#include "schemes/scheme.h"

#include "msime/syllables.h"

#include <algorithm>

namespace msime {

bool reads_as_typed(const Candidate &candidate) {
    return candidate.source.traits().grid_line == GridLine::ReadsTyped;
}

namespace {

constexpr size_t kMaxGridKeys = 48;
constexpr size_t kHelpcodeLetters = 2;

size_t grid_keys_in(const std::string &keys) {
    return keys.size() - static_cast<size_t>(std::count(keys.begin(), keys.end(), '\''));
}

GridConstraints constraints_of(const GridReading &reading) {
    return GridConstraints{GridInput{reading.codes, reading.precise}, reading.cuts, reading.locked, reading.initial};
}

std::string helpcode_letters(KeyGrid grid, const GridHelpcode &helpcode, size_t slot) {
    const char key = helpcode.keys[slot];
    if (helpcode.picked[slot]) return std::string(1, helpcode.picked[slot]);
    if (key >= 'A' && key <= 'Z') return std::string(1, static_cast<char>(key - 'A' + 'a'));
    return grid_letters(grid, key);
}

GridReading parse(KeyGrid grid, const CompositionView &composition) {
    std::string keys;
    std::string typed;
    GridReading reading;
    reading.consumed_raw.push_back(0);
    const std::string &literal = composition.literal();
    for (size_t i = 0; i < composition.keys.size(); ++i) {
        if (composition.keys[i] == '\'') {
            reading.cuts.push_back(keys.size());
            reading.consumed_raw.back() = i + 1;
        } else {
            keys.push_back(composition.keys[i]);
            typed.push_back(literal[i]);
            reading.consumed_raw.push_back(i + 1);
        }
    }
    GridInput input = grid_input(grid, keys, typed);
    reading.codes = std::move(input.codes);
    reading.precise = std::move(input.precise);
    reading.typed_codes = reading.codes;
    reading.typed_precise = reading.precise;
    reading.typed_length = reading.consumed_raw.back();
    for (const auto &lock : composition.grid.locks) reading.locked.push_back(lock.syllable);
    reading.initial = composition.grid.initial;
    reading.single_only = composition.grid.single_only;
    const GridHelpcode &helpcode = composition.grid.helpcode;
    for (size_t i = 0; i < helpcode.keys.size(); ++i) reading.helpcode.push_back(helpcode_letters(grid, helpcode, i));
    return reading;
}

bool joins_locks(const GridState &state, size_t caret) {
    for (size_t i = 1; i < state.locks.size(); ++i) {
        if (state.locks[i].start == caret) return true;
    }
    return false;
}

bool cuttable(const CompositionView &composition) {
    const size_t caret =
        composition.caret == kCaretAtEnd ? composition.keys.size() : static_cast<size_t>(composition.caret);
    const std::string &keys = composition.keys;
    return caret > 0 && keys[caret - 1] != '\'' && (caret == keys.size() || keys[caret] != '\'') &&
           !joins_locks(composition.grid, caret);
}

size_t codes_in(const std::vector<std::string> &syllables) {
    size_t letters = 0;
    for (const auto &syllable : syllables) letters += syllable.size();
    return letters;
}

std::string helpcode_line(const std::vector<std::string> &slots) {
    std::string line = "|";
    for (const auto &letters : slots) {
        std::string shown = letters;
        for (auto &letter : shown) letter = static_cast<char>(letter - 'a' + 'A');
        line += shown.size() > 1 ? "[" + shown + "]" : shown;
    }
    return line;
}

std::vector<GridChoice> helpcode_choices(const std::vector<std::string> &slots) {
    std::vector<std::string> combinations{""};
    for (const auto &letters : slots) {
        std::vector<std::string> next;
        for (const auto &combination : combinations) {
            for (const char letter : letters) next.push_back(combination + static_cast<char>(letter - 'a' + 'A'));
        }
        combinations = std::move(next);
    }
    std::vector<GridChoice> offered;
    if (combinations.size() < 2) return offered;
    for (const auto &combination : combinations) {
        offered.push_back(GridChoice{GridChoiceKind::Helpcode, combination, 0, {}, false});
    }
    return offered;
}

size_t covered_by(const GridReading &reading, int consumed_raw) {
    const auto at =
        std::find(reading.consumed_raw.begin(), reading.consumed_raw.end(), static_cast<size_t>(consumed_raw));
    return static_cast<size_t>(at - reading.consumed_raw.begin());
}

std::string initials_of(const std::string &key) {
    std::string out;
    for (const auto &syllable : split_key(key)) {
        if (!out.empty()) out.push_back('\'');
        out.push_back(syllable.front());
    }
    return out;
}

bool precise_spelling(const SessionOptions &options) {
    return options.grid == KeyGrid::NineKey && options.nine_key_precise;
}

std::string typed_letters(const std::string &key, const std::vector<std::string> &locked, size_t letters) {
    std::string out;
    const Segments syllables = split_key(key);
    for (size_t i = 0; i < syllables.size() && letters > 0; ++i) {
        const size_t wanted = i < locked.size() ? locked[i].size() : syllables[i].size();
        const size_t taken = std::min({wanted, letters, syllables[i].size()});
        if (!out.empty()) out.push_back('\'');
        out += syllables[i].substr(0, taken);
        letters -= taken;
    }
    return out;
}

bool spelled_out(const CompositionView &composition, const SessionOptions &options) {
    return options.mode == InputMode::Japanese || composition.origin == CompositionOrigin::Menu;
}

class NineKeyScheme : public Scheme {
  public:
    explicit NineKeyScheme(bool takes_digits) : takes_digits_(takes_digits) {}

    SpaceAction space(const CompositionView &composition, const std::vector<Candidate> &candidates) const override {
        if (composition.grid.helpcode.open && candidates.empty()) return SpaceAction::Ignore;
        return Scheme::space(composition, candidates);
    }

    KeyAction letter(const CompositionView &composition, const SessionOptions &options, char ch) const override {
        if (options.mode == InputMode::Japanese) return Scheme::letter(composition, options, ch);
        if (ch == '|') return takes_helpcode(composition, options) ? KeyAction::Accept : KeyAction::Reject;
        if (composition.grid.helpcode.open && ch != '\'') {
            const bool fits = composition.grid.helpcode.keys.size() < kHelpcodeLetters &&
                              (grid_is_code(options.grid, ch) || (ch >= 'A' && ch <= 'Z'));
            return fits ? KeyAction::Accept : KeyAction::Reject;
        }
        if (ch == '\'') {
            return options.mode != InputMode::English && cuttable(composition) ? KeyAction::Accept : KeyAction::Reject;
        }
        const bool precise = ch >= 'A' && ch <= 'Z';
        const bool grouped = options.grid != KeyGrid::NineKey && grid_is_code(options.grid, ch);
        return precise || grouped ? take(composition) : KeyAction::Reject;
    }

    void type_into(Composition &composition, const SessionOptions &options, const Resources &resources, char key,
                   const CompositionEdit &edit) const override {
        if (spelled_out(composition.view(), options)) {
            return Scheme::type_into(composition, options, resources, key, edit);
        }
        composition.grid_append(key);
    }

    bool erase_from(Composition &composition, const SessionOptions &options,
                    const CompositionEdit &edit) const override {
        if (spelled_out(composition.view(), options)) return Scheme::erase_from(composition, options, edit);
        return composition.grid_remove_last();
    }

    KeyAction digit(const CompositionView &composition, char digit) const override {
        return takes_digits_ && digit >= '2' && digit <= '9' ? take(composition) : KeyAction::Reject;
    }

    Reading read(const Query &query, const std::string &) const override {
        Reading reading;
        reading.kind = Reading::Kind::Grid;
        reading.input = query.composition.keys;
        reading.grid = parse(query.options.grid, query.composition);
        reading.grid.spelled_only = precise_spelling(query.options);
        if (query.resources.dictionary) segment(query, reading.grid);
        return reading;
    }

    std::string reading_line(const Query &query, const Reading &reading,
                             const std::vector<Candidate> &candidates) const override {
        std::string line = pinyin_line(query, reading, candidates);
        for (size_t i = 1; i < line.size(); ++i) {
            const bool after_palatal = std::string_view("jqxy").find(line[i - 1]) != std::string_view::npos;
            if (line[i] == 'v' && after_palatal) line[i] = 'u';
        }
        if (query.composition.grid.helpcode.open) line += helpcode_line(reading.grid.helpcode);
        return line;
    }

    std::string pinyin_line(const Query &query, const Reading &reading,
                            const std::vector<Candidate> &candidates) const {
        const GridReading &grid = reading.grid;
        if (!query.resources.dictionary) return query.composition.literal();
        const Candidate first = candidates.empty() ? Candidate{} : candidates.front();
        const Source listed = first.source.kind();
        if (listed == Source::English) return first.text.substr(0, grid.typed_codes.size());
        if (listed == Source::Jianpin) return initials_of(first.key);

        if (first.composed && !first.spelling.empty()) {
            std::string spelled = first.spelling;
            std::replace(spelled.begin(), spelled.end(), ' ', '\'');
            return spelled;
        }

        std::string line;
        size_t covered = 0;
        if (reads_as_typed(first)) {
            covered = std::min(covered_by(grid, first.consumed_raw), grid.codes.size());
            line = typed_letters(first.key, grid.locked, covered);
        }
        GridConstraints typed = constraints_of(grid);
        typed.input = GridInput{grid.typed_codes, grid.typed_precise};
        const auto rest = segmenter(query.options.grid).spell(typed, covered, *query.resources.dictionary);
        for (const auto &segment : rest) {
            if (!line.empty() && line.back() != '\'') line.push_back('\'');
            line += segment;
        }
        if (!query.composition.keys.empty() && query.composition.keys.back() == '\'' && !line.empty() &&
            line.back() != '\'') {
            line.push_back('\'');
        }
        return line;
    }

    std::vector<GridPath> segment(const Query &query, const std::string &codes,
                                  const std::string &precise) const override {
        const GridConstraints constraints{GridInput{codes, precise}, {}, {}, 0};
        return segmenter(query.options.grid).paths(constraints, *query.resources.dictionary);
    }

    std::vector<GridChoice> choices(const Query &query, const Reading &reading,
                                    const std::vector<Candidate> &candidates) const override {
        if (query.composition.grid.helpcode.open) return helpcode_choices(reading.grid.helpcode);
        std::vector<GridChoice> offered;
        if (!query.resources.dictionary || reading.grid.codes.empty()) return offered;
        const GridReading &grid = reading.grid;
        GridConstraints constraints = constraints_of(grid);
        constraints.initial = 0;
        size_t from = codes_in(constraints.locked);
        const bool relisting = from >= grid.codes.size() && !constraints.locked.empty();
        if (relisting) {
            const auto &last = query.composition.grid.locks.back();
            from -= constraints.locked.back().size();
            constraints.locked.pop_back();
            const size_t typed = grid.codes.size() - last.padding.size();
            constraints.input.codes.resize(typed);
            constraints.input.precise.resize(typed);
        }
        if (from >= constraints.input.codes.size()) return offered;

        const GridSegmenter &cutter = segmenter(query.options.grid);
        const std::string &codes = constraints.input.codes;
        const size_t remaining = codes.size() - from;
        std::vector<std::string> syllables = cutter.readings(constraints, from, *query.resources.dictionary);
        prefer_first_reading(syllables, candidates, from, remaining);
        const auto add = [&](GridChoiceKind kind, const std::string &text, const std::string &padding) {
            offered.push_back(GridChoice{kind, text, grid.consumed_raw[from], padding, relisting});
        };
        const bool precise = grid.spelled_only;
        for (const auto &syllable : syllables) {
            if (precise && (syllable.size() < 2 || syllable.size() > remaining)) continue;
            const std::string code = grid_encode(query.options.grid, syllable);
            add(GridChoiceKind::Syllable, syllable,
                syllable.size() > remaining ? code.substr(remaining) : std::string());
        }
        const auto letter_kind = precise ? GridChoiceKind::Syllable : GridChoiceKind::Letter;
        for (const auto &letter : cutter.initials(constraints, from)) add(letter_kind, letter, {});
        if (!precise && query.options.grid == KeyGrid::NineKey && query.composition.grid.locks.empty()) {
            add(GridChoiceKind::Digit, codes.substr(0, 1), {});
        }
        return offered;
    }

  private:
    static bool takes_helpcode(const CompositionView &composition, const SessionOptions &options) {
        return options.grid != KeyGrid::NineKey && options.grid_helpcode && options.quanpin_helpcode &&
               options.mode != InputMode::English && !composition.keys.empty() && !composition.grid.helpcode.open &&
               composition.caret == kCaretAtEnd;
    }

    static void prefer_first_reading(std::vector<std::string> &syllables, const std::vector<Candidate> &candidates,
                                     size_t from, size_t remaining) {
        if (candidates.empty() || !reads_as_typed(candidates.front())) return;
        const Segments read = split_key(candidates.front().key);
        size_t skipped = 0;
        size_t index = 0;
        while (index < read.size() && skipped < from) skipped += read[index++].size();
        if (skipped != from || index >= read.size()) return;
        const auto found = std::find(syllables.begin(), syllables.end(), read[index]);
        if (found == syllables.end() || (remaining >= 2 && found->size() > remaining)) return;
        std::rotate(syllables.begin(), found, found + 1);
    }

    KeyAction take(const CompositionView &composition) const {
        return grid_keys_in(composition.keys) < kMaxGridKeys ? KeyAction::Accept : KeyAction::AcceptAfterCommit;
    }

    const GridSegmenter &segmenter(KeyGrid grid) const {
        if (!segmenter_ || segmenter_->grid() != grid) segmenter_ = std::make_unique<GridSegmenter>(grid);
        return *segmenter_;
    }

    void segment(const Query &query, GridReading &grid) const {
        const GridSegmenter &cutter = segmenter(query.options.grid);
        const Dictionary &dictionary = *query.resources.dictionary;
        grid.paths = cutter.paths(constraints_of(grid), dictionary);
        if (grid.paths.empty()) spell_every_key(cutter, dictionary, grid);
        if (grid.paths.empty() && grid.cuts.empty()) keep_longest_spelled_prefix(cutter, dictionary, grid);
        grid.heads = cutter.heads(constraints_of(grid));
    }

    static void spell_every_key(const GridSegmenter &cutter, const Dictionary &dictionary, GridReading &grid) {
        if (!grid.locked.empty() || grid.initial) return;
        GridPath path{cutter.spell(constraints_of(grid), 0, dictionary), false};
        if (path.covered() == grid.codes.size()) grid.spelled = std::move(path);
    }

    static void keep_longest_spelled_prefix(const GridSegmenter &cutter, const Dictionary &dictionary,
                                            GridReading &grid) {
        const size_t shortest = std::max<size_t>(codes_in(grid.locked), 1);
        for (size_t length = grid.codes.size(); length-- > shortest;) {
            GridConstraints prefix = constraints_of(grid);
            prefix.input = GridInput{grid.codes.substr(0, length), grid.precise.substr(0, length)};
            std::vector<GridPath> paths = cutter.paths(prefix, dictionary);
            paths.erase(
                std::remove_if(paths.begin(), paths.end(), [](const GridPath &path) { return !path.tail_complete; }),
                paths.end());
            if (paths.empty()) continue;
            grid.codes.resize(length);
            grid.precise.resize(length);
            grid.consumed_raw.resize(length + 1);
            grid.paths = std::move(paths);
            return;
        }
    }

    bool takes_digits_;
    mutable std::unique_ptr<GridSegmenter> segmenter_;
};

} // namespace

std::unique_ptr<Scheme> make_nine_key_scheme(bool takes_digits) {
    return std::make_unique<NineKeyScheme>(takes_digits);
}

} // namespace msime
