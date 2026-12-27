#include "neural/model.h"
#include "neural_model.h"
#include "support.h"

#include <cmath>

using namespace msime::neural;

namespace {

std::shared_ptr<const Model> parse(const std::string &bytes) {
    return Model::parse(reinterpret_cast<const unsigned char *>(bytes.data()), bytes.size());
}

std::string with(const std::function<void(std::vector<neural_fixture::Tensor> &)> &change) {
    neural_fixture::Spec spec;
    auto parts = neural_fixture::tensors(spec);
    change(parts);
    return neural_fixture::assemble(neural_fixture::config_of(spec), neural_fixture::vocabulary_of(spec), parts);
}

std::string configured(const std::string &config) {
    neural_fixture::Spec spec;
    return neural_fixture::assemble(config, neural_fixture::vocabulary_of(spec), neural_fixture::tensors(spec));
}

size_t find_tensor(const std::vector<neural_fixture::Tensor> &parts, const std::string &name) {
    for (size_t i = 0; i < parts.size(); ++i) {
        if (parts[i].name == name) return i;
    }
    return parts.size();
}

} // namespace

int main() {
    const std::string good = neural_fixture::model_bytes();
    const auto model = parse(good);
    CHECK(model != nullptr);
    CHECK(model->vocab == 13 && model->width == 16 && model->heads == 4 && model->positions == 32);
    CHECK(model->context_characters == 64 && !model->tanh_gelu);
    CHECK(model->license == "Apache-2.0" && model->attribution == "test fixture");
    CHECK(model->encode("我x想") == (std::vector<uint32_t>{3, kUnknownToken, 4}));

    neural_fixture::Spec quantized;
    quantized.quantized = true;
    quantized.tanh_gelu = true;
    quantized.extra_config = ",\"context_chars\":5";
    const auto small = parse(neural_fixture::model_bytes(quantized));
    CHECK(small != nullptr && small->tanh_gelu && small->context_characters == 5);

    size_t accepted = 0;
    for (size_t length = 0; length < good.size(); ++length) accepted += parse(good.substr(0, length)) ? 1 : 0;
    CHECK(accepted == 0);
    CHECK(!parse(good + '\0'));
    CHECK(!Model::parse(nullptr, 100));

    std::string huge = good;
    for (size_t byte = 0; byte < 8; ++byte) huge[byte] = static_cast<char>(0xff);
    CHECK(!parse(huge));

    CHECK(!parse(with([&](auto &parts) { parts.erase(parts.begin() + find_tensor(parts, "pos.weight")); })));
    CHECK(!parse(with([&](auto &parts) { parts[find_tensor(parts, "pos.weight")].shape = {16, 32}; })));
    CHECK(!parse(with([&](auto &parts) { parts[find_tensor(parts, "ln_f.bias")].shape = {8}; })));
    CHECK(!parse(with([&](auto &parts) { parts[find_tensor(parts, "ln_f.bias")].type = "I32"; })));
    CHECK(!parse(with([&](auto &parts) {
        parts[find_tensor(parts, "ln_f.bias")].data.replace(0, 4, std::string("\x00\x00\xc0\x7f", 4));
    })));
    CHECK(!parse(with([&](auto &parts) {
        auto &tensor = parts[find_tensor(parts, "tok.weight")];
        tensor.type = "I8";
        tensor.data.resize(tensor.data.size() / 4);
    })));
    CHECK(!parse(with([&](auto &parts) { parts[0].shape = {size_t{1} << 40, size_t{1} << 40}; })));

    const std::string config = neural_fixture::config_of(neural_fixture::Spec{});
    CHECK(parse(configured(config)));
    for (const char *broken :
         {"{}", "[]", "{\"vocab\":13", "{\"vocab\":14,\"n_layer\":2,\"n_head\":4,\"n_embd\":16,\"context\":32}",
          "{\"vocab\":13,\"n_layer\":2,\"n_head\":3,\"n_embd\":16,\"context\":32}",
          "{\"vocab\":13,\"n_layer\":2,\"n_head\":0,\"n_embd\":16,\"context\":32}",
          "{\"vocab\":13,\"n_layer\":3,\"n_head\":4,\"n_embd\":16,\"context\":32}",
          "{\"vocab\":13,\"n_layer\":2,\"n_head\":4,\"n_embd\":1000000000,\"context\":32}",
          "{\"vocab\":13,\"n_layer\":2,\"n_head\":4,\"n_embd\":16,\"context\":-1}",
          "{\"vocab\":13,\"n_layer\":2,\"n_head\":4,\"n_embd\":16.5,\"context\":32}"}) {
        CHECK(!parse(configured(broken)));
    }

    neural_fixture::Spec spec;
    CHECK(!parse(neural_fixture::assemble(config, "[\"<pad>\"]", neural_fixture::tensors(spec))));
    CHECK(!parse(neural_fixture::assemble(config, std::string(100000, '['), neural_fixture::tensors(spec))));
    std::string deep = good;
    deep.replace(8, 20000, std::string(20000, '['));
    CHECK(!parse(deep));

    size_t survived = 0;
    for (size_t position = 0; position < good.size(); position += 3) {
        std::string flipped = good;
        flipped[position] = static_cast<char>(flipped[position] ^ 0x5a);
        survived += parse(flipped) ? 1 : 0;
    }
    CHECK(survived < good.size());

    neural_fixture::write_file("neural_model_test.bin", good);
    CHECK(Model::load("neural_model_test.bin") != nullptr);
    neural_fixture::write_file("neural_model_test.bin", good.substr(0, good.size() / 2));
    CHECK(Model::load("neural_model_test.bin") == nullptr);
    neural_fixture::write_file("neural_model_test.bin", "");
    CHECK(Model::load("neural_model_test.bin") == nullptr);
    CHECK(Model::load("neural_model_missing.bin") == nullptr);
    CHECK(Model::load(".") == nullptr);
    std::remove("neural_model_test.bin");
    return report();
}
