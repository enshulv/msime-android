#include "support.h"

#include "msime/modes/v_mode.h"
#include "msime/resources/local_tables.h"

int main() {
    std::setvbuf(stdout, nullptr, _IONBF, 0);
    // ---------- local modes ----------
    {
        CHECK(msime::chinese_number(123) == "一百二十三");
        CHECK(msime::chinese_number(10001) == "一万零一");
        CHECK(msime::financial_number(123) == "壹佰贰拾叁");
        double value = 0;
        std::string formatted;
        CHECK(msime::evaluate_expression("1+2*3", &value, &formatted) && formatted == "7");
        CHECK(msime::evaluate_expression("(4+5)/3", &value, &formatted) && formatted == "3");
        CHECK(msime::evaluate_expression("2^10", &value, &formatted) && formatted == "1024");
        CHECK(!msime::evaluate_expression("1+", &value, &formatted));
        auto emoji = msime::query_emoji("weixiao");
        CHECK(!emoji.empty());
    }
    return report();
}
