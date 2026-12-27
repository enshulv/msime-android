#pragma once

#include <cstddef>
#include <cstdint>

namespace msime {
namespace neural {

struct Kernel {
    const char *name;
    float (*dot)(const float *a, const float *b, size_t length);
    float (*dot_quantized)(const float *a, const int8_t *b, size_t length);
};

const Kernel &scalar_kernel();
const Kernel *neon_kernel();
const Kernel &fastest_kernel();

} // namespace neural
} // namespace msime
