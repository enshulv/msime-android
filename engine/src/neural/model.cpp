#include "model.h"

#include "json.h"

#include <algorithm>
#include <cmath>
#include <cstring>
#include <fstream>
#include <map>
#include <optional>

namespace msime {
namespace neural {

namespace {

constexpr size_t kLargestFile = 64u << 20;
constexpr size_t kLargestVocabulary = 1u << 16;
constexpr size_t kLargestWidth = 2048;
constexpr size_t kLargestLayers = 32;
constexpr size_t kLargestPositions = 4096;
constexpr size_t kSpecContextCharacters = 64;
constexpr size_t kReservedTokens = 3;

struct Entry {
    std::string type;
    std::vector<size_t> shape;
    size_t begin = 0;
    size_t end = 0;
};

size_t type_width(const std::string &type) {
    if (type == "F32") return 4;
    if (type == "F16") return 2;
    if (type == "I8") return 1;
    return 0;
}

std::optional<Entry> read_entry(const Json &json, size_t data_size) {
    const Json *type = json.find("dtype");
    const Json *shape = json.find("shape");
    const Json *offsets = json.find("data_offsets");
    if (!type || !shape || !offsets || type->kind != Json::Kind::String || offsets->items.size() != 2) return {};
    Entry entry;
    entry.type = type->string;
    const size_t width = type_width(entry.type);
    const auto begin = offsets->items[0].index();
    const auto end = offsets->items[1].index();
    if (!width || !begin || !end || *begin > *end || *end > data_size) return {};
    entry.begin = *begin;
    entry.end = *end;
    size_t elements = 1;
    for (const auto &item : shape->items) {
        const auto dimension = item.index();
        if (!dimension || *dimension == 0 || *dimension > data_size || elements > data_size / *dimension) return {};
        elements *= *dimension;
        entry.shape.push_back(*dimension);
    }
    if (elements != (entry.end - entry.begin) / width || (entry.end - entry.begin) % width) return {};
    return entry;
}

float half_to_float(uint16_t bits) {
    const float sign = bits & 0x8000 ? -1.0f : 1.0f;
    const int exponent = (bits >> 10) & 0x1f;
    const float mantissa = static_cast<float>(bits & 0x3ff);
    if (exponent == 0x1f) return sign * INFINITY;
    if (exponent == 0) return sign * std::ldexp(mantissa, -24);
    return sign * std::ldexp(mantissa + 1024.0f, exponent - 25);
}

class Tensors {
  public:
    Tensors(std::map<std::string, Entry> entries, const unsigned char *data)
        : entries_(std::move(entries)), data_(data) {}

    bool floats(const std::string &name, std::vector<size_t> shape, std::vector<float> &out) const {
        const Entry *entry = find(name, shape);
        if (!entry || (entry->type != "F32" && entry->type != "F16")) return false;
        const unsigned char *from = data_ + entry->begin;
        const size_t width = type_width(entry->type);
        out.resize((entry->end - entry->begin) / width);
        for (size_t i = 0; i < out.size(); ++i) {
            uint32_t word = 0;
            for (size_t byte = 0; byte < width; ++byte)
                word |= static_cast<uint32_t>(from[i * width + byte]) << (8 * byte);
            if (width == 4)
                std::memcpy(&out[i], &word, sizeof word);
            else
                out[i] = half_to_float(static_cast<uint16_t>(word));
            if (!std::isfinite(out[i])) return false;
        }
        return true;
    }

    bool matrix(const std::string &name, size_t rows, size_t columns, Matrix &out) const {
        out.rows = rows;
        out.columns = columns;
        const Entry *entry = find(name, {rows, columns});
        if (!entry) return false;
        if (entry->type != "I8") return floats(name, {rows, columns}, out.values);
        out.quantized.resize(entry->end - entry->begin);
        std::memcpy(out.quantized.data(), data_ + entry->begin, out.quantized.size());
        return floats(name + ".scale", {rows}, out.scales);
    }

  private:
    std::map<std::string, Entry> entries_;
    const unsigned char *data_;

    const Entry *find(const std::string &name, const std::vector<size_t> &shape) const {
        const auto found = entries_.find(name);
        return found != entries_.end() && found->second.shape == shape ? &found->second : nullptr;
    }
};

std::optional<size_t> dimension(const Json &config, const char *name, size_t largest) {
    const Json *value = config.find(name);
    if (!value) return {};
    const auto number = value->index();
    if (!number || *number == 0 || *number > largest) return {};
    return number;
}

std::optional<Json> embedded(const Json &metadata, const char *name) {
    const Json *text = metadata.find(name);
    if (!text || text->kind != Json::Kind::String) return {};
    return parse_json(text->string);
}

std::string text_of(const Json &metadata, const char *name) {
    const Json *text = metadata.find(name);
    return text && text->kind == Json::Kind::String ? text->string : std::string();
}

bool read_config(const Json &metadata, Model &model, size_t &layers) {
    const auto config = embedded(metadata, "config");
    if (!config) return false;
    const auto vocab = dimension(*config, "vocab", kLargestVocabulary);
    const auto width = dimension(*config, "n_embd", kLargestWidth);
    const auto heads = dimension(*config, "n_head", kLargestWidth);
    const auto depth = dimension(*config, "n_layer", kLargestLayers);
    const auto positions = dimension(*config, "context", kLargestPositions);
    if (!vocab || !width || !heads || !depth || !positions) return false;
    if (*vocab < kReservedTokens || *width % *heads) return false;
    model.vocab = *vocab;
    model.width = *width;
    model.heads = *heads;
    model.positions = *positions;
    layers = *depth;
    const auto characters = dimension(*config, "context_chars", kLargestPositions);
    model.context_characters = std::min(characters.value_or(kSpecContextCharacters), kSpecContextCharacters);
    const Json *tanh = config->find("gelu_tanh");
    model.tanh_gelu = tanh && tanh->boolean;
    return true;
}

bool read_vocabulary(const Json &metadata, Model &model) {
    const auto vocabulary = embedded(metadata, "vocab");
    if (!vocabulary || vocabulary->items.size() != model.vocab) return false;
    for (size_t id = 0; id < vocabulary->items.size(); ++id) {
        const Json &token = vocabulary->items[id];
        if (token.kind != Json::Kind::String) return false;
        if (utf8_characters(token.string).size() == 1)
            model.characters.emplace(token.string, static_cast<uint32_t>(id));
    }
    return true;
}

bool read_block(const Tensors &tensors, const std::string &prefix, size_t width, Block &block) {
    const size_t hidden = 4 * width;
    return tensors.floats(prefix + "ln1.weight", {width}, block.ln1_weight) &&
           tensors.floats(prefix + "ln1.bias", {width}, block.ln1_bias) &&
           tensors.matrix(prefix + "qkv.weight", 3 * width, width, block.qkv) &&
           tensors.floats(prefix + "qkv.bias", {3 * width}, block.qkv_bias) &&
           tensors.matrix(prefix + "proj.weight", width, width, block.proj) &&
           tensors.floats(prefix + "proj.bias", {width}, block.proj_bias) &&
           tensors.floats(prefix + "ln2.weight", {width}, block.ln2_weight) &&
           tensors.floats(prefix + "ln2.bias", {width}, block.ln2_bias) &&
           tensors.matrix(prefix + "fc.weight", hidden, width, block.fc) &&
           tensors.floats(prefix + "fc.bias", {hidden}, block.fc_bias) &&
           tensors.matrix(prefix + "out.weight", width, hidden, block.out) &&
           tensors.floats(prefix + "out.bias", {width}, block.out_bias);
}

} // namespace

std::vector<std::string_view> utf8_characters(std::string_view text) {
    std::vector<std::string_view> out;
    for (size_t start = 0; start < text.size();) {
        size_t end = start + 1;
        while (end < text.size() && (static_cast<unsigned char>(text[end]) & 0xC0) == 0x80) ++end;
        out.push_back(text.substr(start, end - start));
        start = end;
    }
    return out;
}

std::vector<uint32_t> Model::encode(std::string_view text) const {
    std::vector<uint32_t> out;
    for (const auto character : utf8_characters(text)) {
        const auto found = characters.find(std::string(character));
        out.push_back(found == characters.end() ? kUnknownToken : found->second);
    }
    return out;
}

std::shared_ptr<const Model> Model::parse(const unsigned char *bytes, size_t size) {
    if (!bytes || size < 8 || size > kLargestFile) return nullptr;
    uint64_t header_size = 0;
    for (size_t i = 0; i < 8; ++i) header_size |= static_cast<uint64_t>(bytes[i]) << (8 * i);
    if (header_size > size - 8) return nullptr;
    const size_t data_start = 8 + static_cast<size_t>(header_size);
    const size_t data_size = size - data_start;
    const auto header = parse_json({reinterpret_cast<const char *>(bytes) + 8, static_cast<size_t>(header_size)});
    if (!header || header->kind != Json::Kind::Object) return nullptr;
    const Json *metadata = header->find("__metadata__");
    if (!metadata) return nullptr;

    std::map<std::string, Entry> entries;
    size_t covered = 0;
    for (const auto &member : header->members) {
        if (member.first == "__metadata__") continue;
        auto entry = read_entry(member.second, data_size);
        if (!entry) return nullptr;
        covered = std::max(covered, entry->end);
        entries.emplace(member.first, std::move(*entry));
    }
    if (covered != data_size) return nullptr;

    auto model = std::make_shared<Model>();
    size_t layers = 0;
    if (!read_config(*metadata, *model, layers) || !read_vocabulary(*metadata, *model)) return nullptr;
    model->attribution = text_of(*metadata, "attribution");
    model->license = text_of(*metadata, "license");

    const Tensors tensors(std::move(entries), bytes + data_start);
    const size_t width = model->width;
    if (!tensors.matrix("tok.weight", model->vocab, width, model->token) ||
        !tensors.floats("pos.weight", {model->positions, width}, model->position) ||
        !tensors.floats("ln_f.weight", {width}, model->final_weight) ||
        !tensors.floats("ln_f.bias", {width}, model->final_bias))
        return nullptr;
    model->blocks.resize(layers);
    for (size_t layer = 0; layer < layers; ++layer) {
        if (!read_block(tensors, "blocks." + std::to_string(layer) + ".", width, model->blocks[layer])) return nullptr;
    }
    return model;
}

std::shared_ptr<const Model> Model::load(const std::string &path) {
    std::ifstream file(path, std::ios::binary | std::ios::ate);
    if (!file) return nullptr;
    const std::streamoff size = file.tellg();
    if (size <= 0 || static_cast<uint64_t>(size) > kLargestFile) return nullptr;
    std::vector<unsigned char> bytes(static_cast<size_t>(size));
    file.seekg(0);
    if (!file.read(reinterpret_cast<char *>(bytes.data()), size)) return nullptr;
    return parse(bytes.data(), bytes.size());
}

} // namespace neural
} // namespace msime
