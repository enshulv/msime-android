#pragma once

#include <cstdint>
#include <memory>
#include <string>
#include <string_view>
#include <unordered_map>
#include <vector>

namespace msime {
namespace neural {

constexpr uint32_t kUnknownToken = 1;
constexpr uint32_t kStartToken = 2;

struct Matrix {
    size_t rows = 0;
    size_t columns = 0;
    std::vector<float> values;
    std::vector<int8_t> quantized;
    std::vector<float> scales;
};

struct Block {
    std::vector<float> ln1_weight, ln1_bias;
    Matrix qkv;
    std::vector<float> qkv_bias;
    Matrix proj;
    std::vector<float> proj_bias;
    std::vector<float> ln2_weight, ln2_bias;
    Matrix fc;
    std::vector<float> fc_bias;
    Matrix out;
    std::vector<float> out_bias;
};

struct Model {
    size_t vocab = 0;
    size_t width = 0;
    size_t heads = 0;
    size_t positions = 0;
    size_t context_characters = 0;
    bool tanh_gelu = false;
    Matrix token;
    std::vector<float> position;
    std::vector<Block> blocks;
    std::vector<float> final_weight, final_bias;
    std::unordered_map<std::string, uint32_t> characters;
    std::string attribution;
    std::string license;

    std::vector<uint32_t> encode(std::string_view text) const;

    static std::shared_ptr<const Model> parse(const unsigned char *bytes, size_t size);
    static std::shared_ptr<const Model> load(const std::string &path);
};

std::vector<std::string_view> utf8_characters(std::string_view text);

} // namespace neural
} // namespace msime
