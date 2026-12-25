#pragma once

#include <cstddef>
#include <memory>

namespace msime::handwriting {

class ModelFile {
  public:
    static std::unique_ptr<ModelFile> open(const char *path);
    ~ModelFile();
    ModelFile(const ModelFile &) = delete;
    ModelFile &operator=(const ModelFile &) = delete;

    const char *data() const { return data_; }
    size_t size() const { return size_; }

  private:
    ModelFile(const char *data, size_t size) : data_(data), size_(size) {}

    const char *data_;
    size_t size_;
};

bool is_well_formed_model(const char *data, size_t size);

} // namespace msime::handwriting
