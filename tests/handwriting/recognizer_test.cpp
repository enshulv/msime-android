#include "msime/capi/handwriting.h"
#include "support.h"

#include <cstdint>
#include <cstring>
#include <limits>
#include <string>
#include <vector>

namespace {

struct Class {
    std::string label;
    float bias;
};

void put_u32(std::string &out, uint32_t value) {
    for (int i = 0; i < 4; ++i) out.push_back(static_cast<char>((value >> (8 * i)) & 0xff));
}

void put_float(std::string &out, float value) {
    uint32_t bits = 0;
    std::memcpy(&bits, &value, sizeof bits);
    put_u32(out, bits);
}

std::string model_of(const std::vector<Class> &classes) {
    std::string body;
    put_u32(body, 1);
    put_u32(body, static_cast<uint32_t>(classes.size()));
    for (const Class &entry : classes) {
        std::string label = entry.label;
        label.resize(16, '\0');
        body += label;
        put_float(body, entry.bias);
        put_u32(body, 0);
        put_float(body, 0.5f);
        put_u32(body, static_cast<uint32_t>(-1));
        put_float(body, 0.0f);
    }
    std::string out;
    put_u32(out, 0xef71821u ^ static_cast<uint32_t>(body.size() + 4));
    return out + body;
}

std::string write_file(const std::string &name, const std::string &bytes) {
    std::FILE *file = std::fopen(name.c_str(), "wb");
    CHECK(file != nullptr);
    if (file) {
        std::fwrite(bytes.data(), 1, bytes.size(), file);
        std::fclose(file);
    }
    return name;
}

MsimeHandwriting *open_bytes(const std::string &bytes) {
    return msime_handwriting_open(write_file("handwriting_test.model", bytes).c_str());
}

void rejects(const std::string &bytes) {
    MsimeHandwriting *recognizer = open_bytes(bytes);
    CHECK(recognizer == nullptr);
    msime_handwriting_close(recognizer);
}

std::string top(MsimeHandwriting *recognizer, const std::vector<int> &sizes, const std::vector<int> &points,
                int limit = 12) {
    const int count = msime_handwriting_recognize(recognizer, 1000, 1000, sizes.data(), static_cast<int>(sizes.size()),
                                                  points.data(), limit);
    if (count < 0) return "error";
    std::string out;
    for (int i = 0; i < count; ++i) out += msime_handwriting_result(recognizer, i);
    return out;
}

} // namespace

int main() {
    const std::string good = model_of({{"二", 1.0f}, {"一", 3.0f}, {"三", 2.0f}});
    MsimeHandwriting *recognizer = open_bytes(good);
    CHECK(recognizer != nullptr);

    const std::vector<int> one_stroke = {2};
    const std::vector<int> line = {100, 500, 900, 500};
    CHECK(top(recognizer, one_stroke, line) == "一三二");
    CHECK(top(recognizer, one_stroke, line, 1) == "一");
    CHECK(top(recognizer, {1}, {500, 500}) == "一三二");
    CHECK(top(recognizer, one_stroke, {-500, 500, 5000, 500}) == "一三二");

    CHECK(top(recognizer, {}, {}) == "error");
    CHECK(top(recognizer, {0}, {}) == "error");
    CHECK(top(recognizer, one_stroke, line, 0) == "error");
    CHECK(top(recognizer, std::vector<int>(65, 1), std::vector<int>(130, 10)) == "error");
    CHECK(top(recognizer, {513}, std::vector<int>(1026, 10)) == "error");
    CHECK(top(recognizer, std::vector<int>(64, 1), std::vector<int>(128, 10)) == "一三二");
    CHECK(msime_handwriting_recognize(recognizer, 0, 1000, one_stroke.data(), 1, line.data(), 12) == -1);
    CHECK(std::string(msime_handwriting_result(recognizer, 99)).empty());
    CHECK(std::string(msime_handwriting_result(recognizer, -1)).empty());

    std::vector<int> spiral;
    const int turns[4][2] = {{1, 0}, {0, 1}, {-1, 0}, {0, -1}};
    int x = 500;
    int y = 500;
    for (int i = 0; i < 512; ++i) {
        x += turns[i % 4][0] * (i + 1);
        y += turns[i % 4][1] * (i + 1);
        spiral.push_back(x);
        spiral.push_back(y);
    }
    CHECK(top(recognizer, {512}, spiral) == "一三二");
    msime_handwriting_close(recognizer);

    CHECK(msime_handwriting_open("does-not-exist.model") == nullptr);
    CHECK(msime_handwriting_open(nullptr) == nullptr);
    rejects("");
    rejects("PK\x03\x04 not a model");
    for (size_t length = 0; length < good.size(); ++length) rejects(good.substr(0, length));
    rejects(good + "x");

    std::string unterminated_label = good;
    for (int i = 0; i < 16; ++i) unterminated_label[12 + i] = 'a';
    rejects(unterminated_label);

    std::string endless = good;
    const size_t first_terminator = 12 + 16 + 4 + 8;
    for (size_t at = first_terminator; at + 8 <= endless.size(); at += 8) endless[at] = 0;
    endless[endless.size() - 8] = 0;
    rejects(endless);

    std::string too_many = good;
    too_many[8] = 100;
    rejects(too_many);

    rejects(model_of({{"一", std::numeric_limits<float>::quiet_NaN()}}));
    rejects(model_of({}));

    std::remove("handwriting_test.model");
    return report();
}
