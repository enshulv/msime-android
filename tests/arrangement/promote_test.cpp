#include "support.h"

#include "arrangement/promote.h"

#include <string>
#include <vector>

using msime::Candidate;

static std::vector<Candidate> listed(const std::vector<std::string> &words) {
    std::vector<Candidate> out;
    for (const auto &word : words) {
        Candidate candidate;
        candidate.text = word;
        out.push_back(candidate);
    }
    return out;
}

static std::string order(const std::vector<Candidate> &candidates) {
    std::string out;
    for (const auto &candidate : candidates) out += candidate.text;
    return out;
}

int main() {
    const std::vector<std::string> pool = {"甲", "乙", "丙", "丁"};
    {
        auto candidates = listed(pool);
        msime::arrangement::promote(candidates, "丁", pool);
        CHECK(order(candidates) == "甲乙丁丙");
    }
    {
        auto candidates = listed(pool);
        msime::arrangement::promote(candidates, "丙", pool);
        CHECK(order(candidates) == "甲乙丙丁");
    }
    {
        auto candidates = listed({"甲", "乙", "丙", "丁", "戊"});
        candidates[2].fixed_position = 3;
        msime::arrangement::promote(candidates, "戊", {"甲", "乙", "丙", "丁", "戊"});
        CHECK(order(candidates) == "甲乙丙戊丁");
    }
    {
        auto candidates = listed({"甲", "乙", "丙", "丁"});
        candidates[3].fixed_position = 4;
        msime::arrangement::promote(candidates, "丁", pool);
        CHECK(order(candidates) == "甲乙丙丁");
        CHECK(candidates[3].annotation.empty());
    }
    return report();
}
