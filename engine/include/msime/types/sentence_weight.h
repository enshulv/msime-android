#pragma once

#include <cstdint>

namespace msime {

class SentenceWeight {
  public:
    enum class Basis { OwnWeight, DictionaryWeight, BeforePin };

    SentenceWeight() = default;
    static SentenceWeight from_dictionary() { return {Basis::DictionaryWeight, 0}; }
    static SentenceWeight before_pin(int64_t weight) { return {Basis::BeforePin, weight > 0 ? weight : 1}; }

    Basis basis() const { return basis_; }
    bool pinned() const { return basis_ == Basis::BeforePin; }
    int64_t weight_before_pin() const { return weight_; }

    bool operator==(const SentenceWeight &other) const { return basis_ == other.basis_ && weight_ == other.weight_; }

  private:
    SentenceWeight(Basis basis, int64_t weight) : basis_(basis), weight_(weight) {}

    Basis basis_ = Basis::OwnWeight;
    int64_t weight_ = 0;
};

} // namespace msime
