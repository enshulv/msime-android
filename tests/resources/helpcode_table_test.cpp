#include "helpcode_support.h"

#include "msime/resources/helpcode.h"

int main() {
    std::setvbuf(stdout, nullptr, _IONBF, 0);
    const std::string path = write_table("helpcode_table", "\xEF\xBB\xBF# name: x\r\n阿=ek\r\n啊=k\r\n"
                                                           "大=Ab\n小=a*\n多=abc\n两字=ab\n无=\n=ab\n阿=fg\n# 尾=ab\n");
    msime::HelpcodeTable table;
    CHECK(table.load(path));
    CHECK(table.code_of("阿") == "fg");
    CHECK(table.code_of("啊") == "k");
    CHECK(table.code_of("大").empty());
    CHECK(table.code_of("小").empty());
    CHECK(table.code_of("多") == "ab");
    CHECK(table.code_of("两字").empty());
    CHECK(table.code_of("无").empty());
    CHECK(table.code_of("#").empty());
    CHECK(table.size() == 3);

    CHECK(!table.load("missing_codes_file.txt"));
    CHECK(!table.loaded());
    CHECK(table.code_of("阿").empty());
    CHECK(!table.load(write_table("helpcode_table_empty", "# nothing\n")));
    return report();
}
