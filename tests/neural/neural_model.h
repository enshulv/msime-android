#pragma once

#include <algorithm>
#include <cstdint>
#include <cstring>
#include <fstream>
#include <functional>
#include <string>
#include <vector>

namespace neural_fixture {

struct Tensor {
    std::string name;
    std::string type;
    std::vector<size_t> shape;
    std::string data;
};

struct Spec {
    std::vector<std::string> characters{"我", "想", "你", "窝", "象", "泥", "好", "吗", "很", "米"};
    size_t width = 16;
    size_t heads = 4;
    size_t layers = 2;
    size_t positions = 32;
    bool quantized = false;
    bool tanh_gelu = false;
    std::string extra_config;
};

class Random {
  public:
    explicit Random(uint32_t seed) : state_(seed) {}
    uint32_t next() {
        state_ = state_ * 1664525u + 1013904223u;
        return state_ >> 8;
    }
    float unit() { return static_cast<float>(next() % 2001) / 2000.0f - 0.5f; }

  private:
    uint32_t state_;
};

inline std::string floats(const std::vector<float> &values) {
    std::string out(values.size() * 4, '\0');
    for (size_t i = 0; i < values.size(); ++i) {
        uint32_t word = 0;
        std::memcpy(&word, &values[i], 4);
        for (size_t byte = 0; byte < 4; ++byte) out[i * 4 + byte] = static_cast<char>((word >> (8 * byte)) & 0xff);
    }
    return out;
}

inline size_t count_of(const std::vector<size_t> &shape) {
    size_t total = 1;
    for (const size_t dimension : shape) total *= dimension;
    return total;
}

inline std::vector<Tensor> tensors(const Spec &spec) {
    Random random(20261225u);
    const size_t width = spec.width;
    const size_t vocab = spec.characters.size() + 3;
    std::vector<Tensor> out;
    auto plain = [&](const std::string &name, std::vector<size_t> shape, float base, float spread) {
        std::vector<float> values(count_of(shape));
        for (float &value : values) value = base + spread * random.unit();
        out.push_back({name, "F32", shape, floats(values)});
    };
    auto matrix = [&](const std::string &name, size_t rows, size_t columns) {
        if (!spec.quantized) return plain(name, {rows, columns}, 0.0f, 1.0f);
        std::string bytes(rows * columns, '\0');
        for (char &byte : bytes) byte = static_cast<char>(static_cast<int>(random.next() % 255) - 127);
        out.push_back({name, "I8", {rows, columns}, bytes});
        plain(name + ".scale", {rows}, 0.006f, 0.004f);
    };
    matrix("tok.weight", vocab, width);
    plain("pos.weight", {spec.positions, width}, 0.0f, 0.2f);
    for (size_t layer = 0; layer < spec.layers; ++layer) {
        const std::string prefix = "blocks." + std::to_string(layer) + ".";
        plain(prefix + "ln1.weight", {width}, 1.0f, 0.2f);
        plain(prefix + "ln1.bias", {width}, 0.0f, 0.2f);
        matrix(prefix + "qkv.weight", 3 * width, width);
        plain(prefix + "qkv.bias", {3 * width}, 0.0f, 0.2f);
        matrix(prefix + "proj.weight", width, width);
        plain(prefix + "proj.bias", {width}, 0.0f, 0.2f);
        plain(prefix + "ln2.weight", {width}, 1.0f, 0.2f);
        plain(prefix + "ln2.bias", {width}, 0.0f, 0.2f);
        matrix(prefix + "fc.weight", 4 * width, width);
        plain(prefix + "fc.bias", {4 * width}, 0.0f, 0.2f);
        matrix(prefix + "out.weight", width, 4 * width);
        plain(prefix + "out.bias", {width}, 0.0f, 0.2f);
    }
    plain("ln_f.weight", {width}, 1.0f, 0.2f);
    plain("ln_f.bias", {width}, 0.0f, 0.2f);
    return out;
}

inline std::string quoted(const std::string &text) {
    std::string out = "\"";
    for (const char ch : text) {
        if (ch == '"' || ch == '\\') out += '\\';
        out += ch;
    }
    return out + "\"";
}

inline std::string config_of(const Spec &spec) {
    return "{\"vocab\":" + std::to_string(spec.characters.size() + 3) + ",\"n_layer\":" + std::to_string(spec.layers) +
           ",\"n_head\":" + std::to_string(spec.heads) + ",\"n_embd\":" + std::to_string(spec.width) +
           ",\"context\":" + std::to_string(spec.positions) + (spec.tanh_gelu ? ",\"gelu_tanh\":true" : "") +
           spec.extra_config + "}";
}

inline std::string vocabulary_of(const Spec &spec) {
    std::string out = "[\"<pad>\",\"<unk>\",\"<bos>\"";
    for (const auto &character : spec.characters) out += "," + quoted(character);
    return out + "]";
}

inline std::string assemble(const std::string &config, const std::string &vocabulary,
                            const std::vector<Tensor> &parts) {
    std::string header =
        "{\"__metadata__\":{\"format\":\"chinese-ime-lm\",\"version\":\"1\",\"config\":" + quoted(config) +
        ",\"vocab\":" + quoted(vocabulary) + ",\"attribution\":\"test fixture\",\"license\":\"Apache-2.0\"}";
    std::string data;
    for (const auto &tensor : parts) {
        header += "," + quoted(tensor.name) + ":{\"dtype\":\"" + tensor.type + "\",\"shape\":[";
        for (size_t i = 0; i < tensor.shape.size(); ++i) header += (i ? "," : "") + std::to_string(tensor.shape[i]);
        header += "],\"data_offsets\":[" + std::to_string(data.size()) + "," +
                  std::to_string(data.size() + tensor.data.size()) + "]}";
        data += tensor.data;
    }
    header += "}";
    std::string out;
    for (size_t byte = 0; byte < 8; ++byte) out += static_cast<char>((header.size() >> (8 * byte)) & 0xff);
    return out + header + data;
}

inline std::string model_bytes(const Spec &spec = {}) {
    return assemble(config_of(spec), vocabulary_of(spec), tensors(spec));
}

inline std::string unigram_bytes(const std::vector<std::pair<std::string, float>> &favoured) {
    Spec spec;
    spec.layers = 1;
    for (const auto &entry : favoured) {
        if (std::find(spec.characters.begin(), spec.characters.end(), entry.first) == spec.characters.end())
            spec.characters.push_back(entry.first);
    }
    std::vector<Tensor> parts = tensors(spec);
    for (auto &tensor : parts) {
        std::vector<float> values(tensor.data.size() / 4, 0.0f);
        if (tensor.name == "tok.weight") {
            for (size_t row = 3; row < spec.characters.size() + 3; ++row) {
                for (const auto &entry : favoured) {
                    if (entry.first == spec.characters[row - 3]) values[row * spec.width] = entry.second;
                }
            }
        }
        if (tensor.name == "ln_f.bias") values[0] = 1.0f;
        tensor.data = floats(values);
    }
    return assemble(config_of(spec), vocabulary_of(spec), parts);
}

inline void write_file(const std::string &path, const std::string &bytes) {
    std::ofstream out(path, std::ios::binary);
    out.write(bytes.data(), static_cast<std::streamsize>(bytes.size()));
}

} // namespace neural_fixture
