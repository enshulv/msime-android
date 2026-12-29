import heapq
import math
from array import array

SENTENCE_START = "<s>"
SPECIAL_WORDS = ("<unk>", SENTENCE_START, "</s>")
SHIFT = 20
MASK = (1 << SHIFT) - 1


def _sections(path):
    order = 0
    with open(path, encoding="utf-8") as handle:
        for line in handle:
            if line.startswith("\\"):
                head = line.strip()
                order = int(head[1:].split("-")[0]) if head.endswith("-grams:") else 0
                continue
            cells = line.rstrip("\n").split("\t")
            if order and len(cells) >= 2:
                yield order, cells


def _likeliest_words(source, vocabulary, limit):
    words = []
    for order, cells in _sections(source):
        if order > 1:
            break
        if cells[1] in vocabulary:
            words.append((float(cells[0]), cells[1]))
    characters = {word for _, word in words if len(word) == 1}
    longer = ((probability, word) for probability, word in words if len(word) > 1)
    return characters | {word for _, word in heapq.nlargest(max(limit - len(characters), 0), longer)}


def _log(value):
    return math.log10(max(value, 1e-9))


def _divergence(history, probability, lower, claimed, lower_claimed):
    left = max(1.0 - claimed, 1e-6)
    unclaimed = max(1.0 - lower_claimed, 1e-6)
    before = left / unclaimed
    after = (left + probability) / (unclaimed + lower)
    lost = probability * (_log(probability) - _log(after * lower))
    spread = left * (_log(before) - _log(after))
    return history * (lost + spread)


class Model:
    def __init__(self, source, vocabulary, unigram_limit):
        kept = _likeliest_words(source, vocabulary, unigram_limit)
        self.words = []
        self.unigram = array("d")
        unigram_backoff = array("d")
        index = {}
        self.bigram_at = {}
        self.bigram = array("d")
        trigram_keys = array("q")
        trigram = array("d")
        for order, cells in _sections(source):
            text = cells[1].split(" ")
            if order == 1:
                word = text[0]
                if word in SPECIAL_WORDS or word in kept:
                    index[word] = len(self.words)
                    self.words.append(word)
                    self.unigram.append(float(cells[0]))
                    unigram_backoff.append(float(cells[2]) if len(cells) > 2 else 0.0)
                continue
            ids = [index.get(word) for word in text]
            if None in ids:
                continue
            if order == 2:
                self.bigram_at[ids[0] << SHIFT | ids[1]] = len(self.bigram)
                self.bigram.append(float(cells[0]))
            else:
                trigram_keys.append(ids[0] << 2 * SHIFT | ids[1] << SHIFT | ids[2])
                trigram.append(float(cells[0]))
        def history_probability(word):
            return 1.0 if self.words[word] == SENTENCE_START else 10.0 ** self.unigram[word]

        def lower_bigram(first, second):
            at = self.bigram_at.get(first << SHIFT | second)
            return self.bigram[at] if at is not None else unigram_backoff[first] + self.unigram[second]

        claimed, lower_claimed = {}, {}
        for key, at in self.bigram_at.items():
            first = key >> SHIFT
            claimed[first] = claimed.get(first, 0.0) + 10.0 ** self.bigram[at]
            lower_claimed[first] = lower_claimed.get(first, 0.0) + 10.0 ** self.unigram[key & MASK]
        scored = []
        for key, at in self.bigram_at.items():
            first = key >> SHIFT
            scored.append((_divergence(history_probability(first), 10.0 ** self.bigram[at],
                                       10.0 ** self.unigram[key & MASK], claimed[first], lower_claimed[first]), key))
        scored.sort(reverse=True)
        self.ranked_bigrams = array("q", (key for _, key in scored))

        claimed, lower_claimed = {}, {}
        for i, key in enumerate(trigram_keys):
            pair = key >> SHIFT
            claimed[pair] = claimed.get(pair, 0.0) + 10.0 ** trigram[i]
            lower_claimed[pair] = lower_claimed.get(pair, 0.0) + 10.0 ** lower_bigram(pair & MASK, key & MASK)
        scored = []
        for i, key in enumerate(trigram_keys):
            pair = key >> SHIFT
            at = self.bigram_at.get(pair)
            if at is None:
                continue
            history = history_probability(pair >> SHIFT) * 10.0 ** self.bigram[at]
            gain = _divergence(history, 10.0 ** trigram[i], 10.0 ** lower_bigram(pair & MASK, key & MASK),
                               claimed[pair], lower_claimed[pair])
            scored.append((gain, key, trigram[i]))
        scored.sort(reverse=True)
        self.ranked_trigrams = scored

    def write(self, target, bigram_limit, trigram_limit):
        kept = set(self.ranked_bigrams[:bigram_limit])
        trigrams = []
        for _, key, probability in self.ranked_trigrams:
            if len(trigrams) >= trigram_limit:
                break
            if key >> SHIFT in kept:
                trigrams.append((key, probability))
        trigrams.sort()

        def backoffs(extensions, lower):
            claimed, lower_claimed = {}, {}
            for history, word, probability in extensions:
                claimed[history] = claimed.get(history, 0.0) + 10.0 ** probability
                lower_claimed[history] = lower_claimed.get(history, 0.0) + 10.0 ** lower(history, word)
            return {history: math.log10(max(1.0 - value, 1e-6) / max(1.0 - lower_claimed[history], 1e-6))
                    for history, value in claimed.items()}

        first_backoff = backoffs(((key >> SHIFT, key & MASK, self.bigram[self.bigram_at[key]]) for key in kept),
                                 lambda history, word: self.unigram[word])

        def lower_of_pair(pair, word):
            second = pair & MASK
            key = second << SHIFT | word
            if key in kept:
                return self.bigram[self.bigram_at[key]]
            return first_backoff.get(second, 0.0) + self.unigram[word]

        second_backoff = backoffs(((key >> SHIFT, key & MASK, probability) for key, probability in trigrams),
                                  lower_of_pair)
        words = self.words
        with open(target, "w", encoding="utf-8", newline="\n") as out:
            out.write("\\data\\\nngram 1=%d\nngram 2=%d\n" % (len(words), len(kept)))
            if trigrams:
                out.write("ngram 3=%d\n" % len(trigrams))
            out.write("\n\\1-grams:\n")
            for i, word in enumerate(words):
                out.write("%.6g\t%s\t%.6g\n" % (self.unigram[i], word, first_backoff.get(i, 0.0)))
            out.write("\n\\2-grams:\n")
            for key in sorted(kept):
                row = "%.6g\t%s %s" % (self.bigram[self.bigram_at[key]], words[key >> SHIFT], words[key & MASK])
                if trigrams:
                    row += "\t%.6g" % second_backoff.get(key, 0.0)
                out.write(row + "\n")
            if trigrams:
                out.write("\n\\3-grams:\n")
                for key, probability in trigrams:
                    out.write("%.6g\t%s %s %s\n" % (probability, words[key >> 2 * SHIFT],
                                                    words[key >> SHIFT & MASK], words[key & MASK]))
            out.write("\n\\end\\\n")
        return len(words), len(kept), len(trigrams)


def prune(source, target, vocabulary, unigram_limit, bigram_limit, trigram_limit=0):
    Model(source, vocabulary, unigram_limit).write(target, bigram_limit, trigram_limit)
