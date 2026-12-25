#include "msime/capi/handwriting.h"

#include <algorithm>
#include <memory>
#include <string>
#include <utility>
#include <vector>

#include "handwriting/model_file.h"
#include "handwriting/zinnia/zinnia.h"

struct MsimeHandwriting {
    std::unique_ptr<msime::handwriting::ModelFile> file;
    std::unique_ptr<zinnia::Recognizer> recognizer;
    std::vector<std::string> results;
};

namespace {

constexpr int kMaxStrokes = 64;
constexpr int kMaxPointsPerStroke = 512;
constexpr int kMaxSide = 10000;

bool fill(zinnia::Character &character, int width, int height, const int *stroke_sizes, int stroke_count,
          const int *points) {
    character.set_width(static_cast<size_t>(width));
    character.set_height(static_cast<size_t>(height));
    for (int stroke = 0; stroke < stroke_count; ++stroke) {
        const int size = stroke_sizes[stroke];
        if (size <= 0 || size > kMaxPointsPerStroke) return false;
        for (int i = 0; i < size; ++i, points += 2) {
            character.add(static_cast<size_t>(stroke), std::clamp(points[0], 0, width),
                          std::clamp(points[1], 0, height));
        }
    }
    return true;
}

} // namespace

MsimeHandwriting *msime_handwriting_open(const char *model_path) {
    auto file = msime::handwriting::ModelFile::open(model_path);
    if (!file || !msime::handwriting::is_well_formed_model(file->data(), file->size())) return nullptr;
    std::unique_ptr<zinnia::Recognizer> recognizer(zinnia::Recognizer::create());
    if (!recognizer->open(file->data(), file->size())) return nullptr;
    return new MsimeHandwriting{std::move(file), std::move(recognizer), {}};
}

void msime_handwriting_close(MsimeHandwriting *recognizer) {
    delete recognizer;
}

int msime_handwriting_recognize(MsimeHandwriting *recognizer, int width, int height, const int *stroke_sizes,
                                int stroke_count, const int *points, int limit) {
    if (!recognizer) return -1;
    recognizer->results.clear();
    if (width <= 0 || width > kMaxSide || height <= 0 || height > kMaxSide) return -1;
    if (stroke_count <= 0 || stroke_count > kMaxStrokes || !stroke_sizes || !points || limit <= 0) return -1;

    std::unique_ptr<zinnia::Character> character(zinnia::Character::create());
    if (!fill(*character, width, height, stroke_sizes, stroke_count, points)) return -1;
    std::unique_ptr<zinnia::Result> found(recognizer->recognizer->classify(*character, static_cast<size_t>(limit)));
    if (!found) return -1;
    for (size_t i = 0; i < found->size(); ++i) recognizer->results.emplace_back(found->value(i));
    return static_cast<int>(recognizer->results.size());
}

const char *msime_handwriting_result(const MsimeHandwriting *recognizer, int index) {
    if (!recognizer || index < 0 || static_cast<size_t>(index) >= recognizer->results.size()) return "";
    return recognizer->results[static_cast<size_t>(index)].c_str();
}
