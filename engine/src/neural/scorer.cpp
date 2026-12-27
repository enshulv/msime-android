#include "scorer.h"

#include <algorithm>
#include <cmath>
#include <limits>
#include <numeric>

namespace msime {
namespace neural {

namespace {

constexpr float kNormEpsilon = 1e-5f;

void layer_norm(const float *input, const std::vector<float> &weight, const std::vector<float> &bias, float *output) {
    const size_t width = weight.size();
    float sum = 0.0f;
    for (size_t i = 0; i < width; ++i) sum += input[i];
    const float mean = sum / static_cast<float>(width);
    float squares = 0.0f;
    for (size_t i = 0; i < width; ++i) squares += (input[i] - mean) * (input[i] - mean);
    const float inverse = 1.0f / std::sqrt(squares / static_cast<float>(width) + kNormEpsilon);
    for (size_t i = 0; i < width; ++i) output[i] = (input[i] - mean) * inverse * weight[i] + bias[i];
}

float erf_approximation(float x) {
    const float sign = x < 0.0f ? -1.0f : 1.0f;
    const float magnitude = std::fabs(x);
    const float t = 1.0f / (1.0f + 0.3275911f * magnitude);
    const float poly = t * (0.2548296f + t * (-0.28449674f + t * (1.4214137f + t * (-1.453152f + t * 1.0614054f))));
    return sign * (1.0f - poly * std::exp(-magnitude * magnitude));
}

float exact_gelu(float x) {
    return 0.5f * x * (1.0f + erf_approximation(x * 0.70710678f));
}

float tanh_gelu(float x) {
    return 0.5f * x * (1.0f + std::tanh(0.79788456f * (x + 0.044715f * x * x * x)));
}

} // namespace

Scorer::Scorer(std::shared_ptr<const Model> model, const Kernel &kernel)
    : model_(std::move(model)), kernel_(kernel),
      keys_(model_->blocks.size(), std::vector<float>(model_->positions * model_->width)), values_(keys_) {}

float Scorer::row_dot(const Matrix &matrix, size_t row, const float *input) const {
    const size_t offset = row * matrix.columns;
    if (matrix.quantized.empty()) return kernel_.dot(input, matrix.values.data() + offset, matrix.columns);
    return kernel_.dot_quantized(input, matrix.quantized.data() + offset, matrix.columns) * matrix.scales[row];
}

void Scorer::linear(const Matrix &matrix, const std::vector<float> &bias, const float *input, float *output) const {
    for (size_t row = 0; row < matrix.rows; ++row) output[row] = row_dot(matrix, row, input) + bias[row];
}

Scorer::State Scorer::forward(uint32_t token, size_t position) {
    ++positions_run_;
    const Model &model = *model_;
    const size_t width = model.width;
    const size_t head_width = width / model.heads;
    const float attention_scale = 1.0f / std::sqrt(static_cast<float>(head_width));
    const auto gelu = model.tanh_gelu ? &tanh_gelu : &exact_gelu;

    std::vector<float> x(width);
    const size_t row = token * width;
    for (size_t i = 0; i < width; ++i) {
        const float embedded = model.token.quantized.empty()
                                   ? model.token.values[row + i]
                                   : static_cast<float>(model.token.quantized[row + i]) * model.token.scales[token];
        x[i] = embedded + model.position[position * width + i];
    }

    std::vector<float> normalized(width), qkv(3 * width), attended(width), projected(width), hidden(4 * width);
    std::vector<float> scores(position + 1);
    for (size_t layer = 0; layer < model.blocks.size(); ++layer) {
        const Block &block = model.blocks[layer];
        layer_norm(x.data(), block.ln1_weight, block.ln1_bias, normalized.data());
        linear(block.qkv, block.qkv_bias, normalized.data(), qkv.data());
        std::copy_n(qkv.data() + width, width, keys_[layer].data() + position * width);
        std::copy_n(qkv.data() + 2 * width, width, values_[layer].data() + position * width);

        std::fill(attended.begin(), attended.end(), 0.0f);
        for (size_t head = 0; head < model.heads; ++head) {
            const size_t start = head * head_width;
            float highest = -std::numeric_limits<float>::infinity();
            for (size_t step = 0; step <= position; ++step) {
                scores[step] = kernel_.dot(qkv.data() + start, keys_[layer].data() + step * width + start, head_width) *
                               attention_scale;
                highest = std::max(highest, scores[step]);
            }
            float sum = 0.0f;
            for (float &score : scores) {
                score = std::exp(score - highest);
                sum += score;
            }
            for (size_t step = 0; step <= position; ++step) {
                const float weight = scores[step] / sum;
                const float *value = values_[layer].data() + step * width + start;
                for (size_t i = 0; i < head_width; ++i) attended[start + i] += weight * value[i];
            }
        }
        linear(block.proj, block.proj_bias, attended.data(), projected.data());
        for (size_t i = 0; i < width; ++i) x[i] += projected[i];

        layer_norm(x.data(), block.ln2_weight, block.ln2_bias, normalized.data());
        linear(block.fc, block.fc_bias, normalized.data(), hidden.data());
        for (float &value : hidden) value = gelu(value);
        linear(block.out, block.out_bias, hidden.data(), projected.data());
        for (size_t i = 0; i < width; ++i) x[i] += projected[i];
    }

    State state;
    state.hidden.resize(width);
    layer_norm(x.data(), model.final_weight, model.final_bias, state.hidden.data());
    return state;
}

float Scorer::log_probability(State &state, uint32_t token) const {
    const Model &model = *model_;
    if (!state.normalized) {
        std::vector<float> logits(model.vocab);
        float highest = -std::numeric_limits<float>::infinity();
        for (size_t row = 0; row < model.vocab; ++row) {
            logits[row] = row_dot(model.token, row, state.hidden.data());
            highest = std::max(highest, logits[row]);
        }
        float sum = 0.0f;
        for (const float logit : logits) sum += std::exp(logit - highest);
        state.normalizer = highest + std::log(sum);
        state.normalized = true;
    }
    return row_dot(model.token, token, state.hidden.data()) - state.normalizer;
}

std::vector<uint32_t> Scorer::prefix_tokens(const std::string &context, size_t longest) const {
    const size_t positions = model_->positions;
    const size_t room = positions > longest + 1 ? positions - longest - 1 : 0;
    const std::vector<uint32_t> encoded = model_->encode(context);
    const size_t kept = std::min({encoded.size(), room, model_->context_characters});
    std::vector<uint32_t> tokens{kStartToken};
    tokens.insert(tokens.end(), encoded.end() - static_cast<std::ptrdiff_t>(kept), encoded.end());
    return tokens;
}

bool Scorer::start(std::vector<uint32_t> prefix, const std::atomic<bool> *cancelled) {
    if (prefix == prefix_) return true;
    prefix_.clear();
    run_.clear();
    states_.clear();
    for (size_t position = 0; position < prefix.size(); ++position) {
        if (cancelled && cancelled->load()) return false;
        prefix_state_ = forward(prefix[position], position);
    }
    prefix_ = std::move(prefix);
    return true;
}

std::vector<float> Scorer::score(const std::string &context, const std::vector<std::string> &candidates,
                                 const std::atomic<bool> *cancelled) {
    std::vector<std::vector<uint32_t>> tails;
    size_t longest = 0;
    for (const auto &candidate : candidates) {
        tails.push_back(model_->encode(candidate));
        longest = std::max(longest, tails.back().size());
    }
    if (tails.empty() || !start(prefix_tokens(context, longest), cancelled)) return {};
    const size_t limit = model_->positions > prefix_.size() ? model_->positions - prefix_.size() : 1;
    for (auto &tail : tails) {
        if (tail.size() > limit) tail.resize(limit);
    }

    std::vector<size_t> order(tails.size());
    std::iota(order.begin(), order.end(), size_t{0});
    std::sort(order.begin(), order.end(), [&](size_t a, size_t b) { return tails[a] < tails[b]; });

    std::vector<float> out(tails.size(), -std::numeric_limits<float>::infinity());
    for (const size_t index : order) {
        const auto &tail = tails[index];
        if (tail.empty()) continue;
        size_t shared = 0;
        while (shared < run_.size() && shared + 1 < tail.size() && run_[shared] == tail[shared]) ++shared;
        float total = log_probability(prefix_state_, tail[0]);
        for (size_t next = 1; next < tail.size(); ++next) {
            const size_t step = next - 1;
            if (step >= shared) {
                if (cancelled && cancelled->load()) return {};
                run_.resize(step);
                states_.resize(step);
                states_.push_back(forward(tail[step], prefix_.size() + step));
                run_.push_back(tail[step]);
            }
            total += log_probability(states_[step], tail[next]);
        }
        out[index] = total / static_cast<float>(tail.size());
        if (!std::isfinite(out[index])) return {};
    }
    return out;
}

} // namespace neural
} // namespace msime
