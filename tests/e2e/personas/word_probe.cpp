#include <cstdio>
#include <iostream>
#include <string>
#include <vector>

#include "msime/capi.h"

// stdin: scheme <TAB> keys <TAB> word [<TAB> helpcode file]; stdout: the line, the rank of the word
// (0 = not offered, -1 = committed by itself) and the first candidates.
int main(int argc, char **argv) {
    if (argc != 2) return 2;
    const std::string dict = argv[1];
    std::string line;
    while (std::getline(std::cin, line)) {
        std::vector<std::string> field;
        for (size_t at = 0, tab; at <= line.size(); at = tab + 1) {
            tab = line.find('\t', at);
            if (tab == std::string::npos) tab = line.size();
            field.push_back(line.substr(at, tab - at));
        }
        if (field.size() < 3) continue;
        const int scheme = std::stoi(field[0]);
        MsimeSession *session = msime_create();
        if (!msime_init(session, (dict + "/pinyin.dict").c_str(), (dict + "/english.dict").c_str(), "")) return 3;
        if (scheme == 3 && !msime_load_wubi_dict(session, (dict + "/wubi.dict").c_str())) return 3;
        if (scheme == 4 && !msime_load_zhuyin_dict(session, (dict + "/zhuyin.dict").c_str())) return 3;
        msime_set_scheme(session, scheme);
        if (field.size() > 3 && !msime_set_helpcode(session, field[3].c_str())) return 3;
        std::string own;
        for (char key : field[1]) {
            if (scheme == 2)
                msime_input_digit(session, key);
            else
                msime_input_letter(session, key);
            own += msime_key_commit(session);
        }
        const std::string word = field[2];
        int rank = own == word ? -1 : 0;
        std::string shown;
        const int count = msime_candidate_count(session);
        for (int i = 0; i < count; ++i) {
            const std::string text = msime_candidate_text(session, i);
            if (rank == 0 && text == word) rank = i + 1;
            if (i < 6) shown += (i ? " " : "") + text;
        }
        if (rank == 0 && std::string(msime_preedit(session)) == word) rank = 1;
        std::printf("%s\t%d\t%s|%s\n", line.c_str(), rank, shown.c_str(), msime_preedit(session));
        msime_destroy(session);
    }
}
