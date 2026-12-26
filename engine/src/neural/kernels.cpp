#include "kernels.h"

#if defined(__aarch64__)
#include <arm_neon.h>
#endif

namespace msime {
namespace neural {

namespace {

constexpr size_t kLanes = 8;

template <class Weight>
float finish(const float (&partial)[kLanes], const float *a, const Weight *b, size_t from, size_t length) {
    float total = 0.0f;
    for (size_t lane = 0; lane < kLanes; ++lane) total += partial[lane];
    for (size_t i = from; i < length; ++i) total += a[i] * static_cast<float>(b[i]);
    return total;
}

template <class Weight> float dot_scalar(const float *a, const Weight *b, size_t length) {
    float partial[kLanes] = {};
    const size_t blocked = length - length % kLanes;
    for (size_t i = 0; i < blocked; i += kLanes) {
        for (size_t lane = 0; lane < kLanes; ++lane) partial[lane] += a[i + lane] * static_cast<float>(b[i + lane]);
    }
    return finish(partial, a, b, blocked, length);
}

#if defined(__aarch64__)
float dot_neon(const float *a, const float *b, size_t length) {
    float32x4_t low = vdupq_n_f32(0.0f), high = vdupq_n_f32(0.0f);
    const size_t blocked = length - length % kLanes;
    for (size_t i = 0; i < blocked; i += kLanes) {
        low = vfmaq_f32(low, vld1q_f32(a + i), vld1q_f32(b + i));
        high = vfmaq_f32(high, vld1q_f32(a + i + 4), vld1q_f32(b + i + 4));
    }
    float partial[kLanes];
    vst1q_f32(partial, low);
    vst1q_f32(partial + 4, high);
    return finish(partial, a, b, blocked, length);
}

float dot_quantized_neon(const float *a, const int8_t *b, size_t length) {
    float32x4_t low = vdupq_n_f32(0.0f), high = vdupq_n_f32(0.0f);
    const size_t blocked = length - length % kLanes;
    for (size_t i = 0; i < blocked; i += kLanes) {
        const int16x8_t wide = vmovl_s8(vld1_s8(b + i));
        low = vfmaq_f32(low, vld1q_f32(a + i), vcvtq_f32_s32(vmovl_s16(vget_low_s16(wide))));
        high = vfmaq_f32(high, vld1q_f32(a + i + 4), vcvtq_f32_s32(vmovl_s16(vget_high_s16(wide))));
    }
    float partial[kLanes];
    vst1q_f32(partial, low);
    vst1q_f32(partial + 4, high);
    return finish(partial, a, b, blocked, length);
}
#endif

} // namespace

const Kernel &scalar_kernel() {
    static const Kernel kernel{"scalar", &dot_scalar<float>, &dot_scalar<int8_t>};
    return kernel;
}

const Kernel *neon_kernel() {
#if defined(__aarch64__)
    static const Kernel kernel{"neon", &dot_neon, &dot_quantized_neon};
    return &kernel;
#else
    return nullptr;
#endif
}

const Kernel &fastest_kernel() {
    const Kernel *neon = neon_kernel();
    return neon ? *neon : scalar_kernel();
}

} // namespace neural
} // namespace msime
