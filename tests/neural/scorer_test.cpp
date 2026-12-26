#include "neural/scorer.h"
#include "neural_model.h"
#include "reference_scores.h"
#include "support.h"

#include <cmath>

using namespace msime::neural;

namespace {

constexpr float kReferenceTolerance = 2e-4f;
constexpr float kKernelTolerance = 1e-4f;

const std::vector<std::string> kCandidates{"我想你", "窝象泥", "我想", "你好吗", "很好", "我", "x米"};

std::shared_ptr<const Model> fixture(const neural_fixture::Spec &spec) {
    const std::string bytes = neural_fixture::model_bytes(spec);
    return Model::parse(reinterpret_cast<const unsigned char *>(bytes.data()), bytes.size());
}

bool close_to(const std::vector<float> &actual, const std::vector<float> &expected, float tolerance) {
    if (actual.size() != expected.size()) return false;
    for (size_t i = 0; i < actual.size(); ++i) {
        if (!(std::fabs(actual[i] - expected[i]) <= tolerance)) return false;
    }
    return true;
}

void kernels_agree() {
    const Kernel *neon = neon_kernel();
    if (!neon) {
        std::printf("neon kernel not built on this architecture\n");
        return;
    }
    neural_fixture::Random random(7);
    for (size_t length = 0; length <= 67; ++length) {
        std::vector<float> a(length), b(length);
        std::vector<int8_t> q(length);
        for (size_t i = 0; i < length; ++i) {
            a[i] = random.unit() * 4;
            b[i] = random.unit() * 4;
            q[i] = static_cast<int8_t>(static_cast<int>(random.next() % 255) - 127);
        }
        const float tolerance = 1e-5f * (1.0f + static_cast<float>(length) * 8.0f);
        CHECK(std::fabs(neon->dot(a.data(), b.data(), length) - scalar_kernel().dot(a.data(), b.data(), length)) <=
              tolerance);
        CHECK(std::fabs(neon->dot_quantized(a.data(), q.data(), length) -
                        scalar_kernel().dot_quantized(a.data(), q.data(), length)) <= tolerance * 64);
    }
    for (const bool quantized : {false, true}) {
        neural_fixture::Spec spec;
        spec.quantized = quantized;
        Scorer scalar(fixture(spec), scalar_kernel()), vector(fixture(spec), *neon);
        CHECK(close_to(vector.score("我想", kCandidates), scalar.score("我想", kCandidates), kKernelTolerance));
    }
}

} // namespace

int main() {
    neural_fixture::Spec plain;
    neural_fixture::Spec quantized;
    quantized.quantized = true;

    Scorer scorer(fixture(plain), scalar_kernel());
    const auto scores = scorer.score("我很好", kCandidates);
    CHECK(close_to(scores, REFERENCE_PLAIN, kReferenceTolerance));
    Scorer compact(fixture(quantized), scalar_kernel());
    CHECK(close_to(compact.score("我很好", kCandidates), REFERENCE_QUANTIZED, kReferenceTolerance));
    CHECK(close_to(compact.score("", kCandidates), REFERENCE_NO_CONTEXT, kReferenceTolerance));

    const size_t once = scorer.positions_run();
    CHECK(close_to(scorer.score("我很好", kCandidates), scores, 0.0f));
    CHECK(scorer.positions_run() - once < once);

    for (size_t i = 0; i < kCandidates.size(); ++i) {
        Scorer alone(fixture(plain), scalar_kernel());
        CHECK(close_to(alone.score("我很好", {kCandidates[i], "我想你"}), {scores[i], scores[0]}, 1e-5f));
    }

    CHECK(!close_to(scorer.score("你吗", kCandidates), scores, kReferenceTolerance));
    CHECK(close_to(scorer.score("我很好", kCandidates), scores, 0.0f));

    CHECK(scorer.score("我", {}).empty());
    CHECK(std::isinf(scorer.score("我", {"", "我"})[0]));

    std::string long_text;
    for (int i = 0; i < 60; ++i) long_text += "好";
    const auto clipped = scorer.score(long_text, {long_text, "我"});
    CHECK(clipped.size() == 2 && std::isfinite(clipped[0]) && std::isfinite(clipped[1]));

    neural_fixture::Spec windowed;
    windowed.extra_config = ",\"context_chars\":2";
    Scorer narrow(fixture(windowed), scalar_kernel());
    const auto near = narrow.score("很好", {"我想"});
    CHECK(close_to(narrow.score("吗吗吗很好", {"我想"}), near, 0.0f));
    CHECK(!close_to(narrow.score("很吗", {"我想"}), near, 1e-6f));

    neural_fixture::Spec approximated;
    approximated.tanh_gelu = true;
    Scorer approximate(fixture(approximated), scalar_kernel());
    const auto other = approximate.score("我很好", kCandidates);
    CHECK(!close_to(other, scores, 0.0f));
    CHECK(close_to(other, scores, 0.05f));

    std::atomic<bool> cancelled{true};
    Scorer stopped(fixture(plain), scalar_kernel());
    CHECK(stopped.score("我很好", kCandidates, &cancelled).empty());
    CHECK(stopped.positions_run() == 0);
    cancelled = false;
    CHECK(close_to(stopped.score("我很好", kCandidates, &cancelled), scores, 0.0f));

    kernels_agree();
    return report();
}
