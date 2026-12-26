#include "language_support.h"

#include "msime/resources/language_model.h"

#include <chrono>
#include <cstdlib>
#include <string>
#include <thread>

using namespace msime;

int main() {
    std::setvbuf(stdout, nullptr, _IONBF, 0);
    std::thread([] {
        std::this_thread::sleep_for(std::chrono::seconds(20));
        std::puts("FAIL: phrase_log10 did not return");
        std::_Exit(1);
    }).detach();

    LanguageModel model;
    CHECK(model.load(build_model("language_model_phrase", {{{"中华人民", -2.0}, {"共和国", -4.0}}, {}})));
    const double clean = model.phrase_log10("中华人民");
    CHECK(model.phrase_log10("") == 0.0);
    CHECK(model.phrase_log10("\x80\x80") < -3.5);
    CHECK(model.phrase_log10("\xe4\xb8") < -3.5);
    CHECK(model.phrase_log10("中华人民\x80") < clean);
    CHECK(model.phrase_log10("中华人民\xe4\xb8") < clean);
    return report();
}
