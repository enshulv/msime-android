#include "grid_fixture.h"

using grid_fixture::typed;

int main() {
    {
        grid_fixture::Words words;
        words.pinyin = {{"zhong'gu", "中古", 900}, {"zhong'guo", "中国", 500}, {"zu'guo", "祖国", 999},
                        {"chu'shen", "出身", 800}, {"cheng'shi", "城市", 400}, {"cun'shang", "村上", 999}};
        grid_fixture::Session session("initials", words);
        MsimeSession *s = session.s;
        msime_set_scheme(s, 0);
        CHECK_TEXT(typed(s, "zhg"), "中古 | 中国");
        CHECK_TEXT(typed(s, "chsh"), "出身 | 城市");
    }
    return report();
}
