#include "arrangement/arrangement.h"
#include "support.h"

using namespace msime;

int main() {
    std::vector<Candidate> rows;
    for (const char *word : {"整句", "甲", "甲一", "甲二", "甲三"}) {
        Candidate row;
        row.text = word;
        row.whole = rows.empty();
        row.source = CandidateSource(rows.empty() ? source::kSentence : source::kQuanpin);
        row.consumed_raw = row.whole ? 6 : 4;
        rows.push_back(row);
    }
    arrangement::list_longer_words_first(rows);
    std::string order;
    for (const auto &row : rows) order += row.text;
    CHECK(order == "整句甲一甲二甲甲三");
    return report();
}
