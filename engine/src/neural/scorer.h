#pragma once

#include "kernels.h"
#include "model.h"

#include <atomic>
#include <memory>
#include <string>
#include <vector>

namespace msime {
namespace neural {

class Scorer {
  public:
    explicit Scorer(std::shared_ptr<const Model> model, const Kernel &kernel = fastest_kernel());

    std::vector<float> score(const std::string &context, const std::vector<std::string> &candidates,
                             const std::atomic<bool> *cancelled = nullptr);
    size_t positions_run() const { return positions_run_; }

  private:
    struct State {
        std::vector<float> hidden;
        float normalizer = 0;
        bool normalized = false;
    };

    std::shared_ptr<const Model> model_;
    const Kernel &kernel_;
    std::vector<std::vector<float>> keys_, values_;
    std::vector<uint32_t> prefix_;
    State prefix_state_;
    std::vector<uint32_t> run_;
    std::vector<State> states_;
    size_t positions_run_ = 0;

    std::vector<uint32_t> prefix_tokens(const std::string &context, size_t longest) const;
    bool start(std::vector<uint32_t> prefix, const std::atomic<bool> *cancelled);
    State forward(uint32_t token, size_t position);
    float log_probability(State &state, uint32_t token) const;
    void linear(const Matrix &matrix, const std::vector<float> &bias, const float *input, float *output) const;
    float row_dot(const Matrix &matrix, size_t row, const float *input) const;
};

} // namespace neural
} // namespace msime
