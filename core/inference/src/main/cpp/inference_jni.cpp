#include <jni.h>

#include "llama.h"

#include <algorithm>
#include <cstdint>
#include <limits>
#include <mutex>
#include <string>
#include <string_view>
#include <vector>

namespace {

constexpr int32_t kMaxContextTokens = 4096;
constexpr int32_t kBatchTokens = 512;
std::once_flag backend_init_flag;

struct ModelState {
    llama_model * model = nullptr;
    llama_context * context = nullptr;
    const llama_vocab * vocab = nullptr;
    uint32_t context_tokens = 0;
    std::mutex mutex;
};

struct BatchGuard {
    llama_batch_ext * batch = nullptr;
    ~BatchGuard() {
        if (batch != nullptr) {
            llama_batch_ext_free(batch);
        }
    }
};

struct SamplerGuard {
    llama_sampler * sampler = nullptr;
    ~SamplerGuard() {
        if (sampler != nullptr) {
            llama_sampler_free(sampler);
        }
    }
};

void throw_java(JNIEnv * env, const char * class_name, const char * message) {
    jclass exception_class = env->FindClass(class_name);
    if (exception_class != nullptr) {
        env->ThrowNew(exception_class, message);
        env->DeleteLocalRef(exception_class);
    }
}

void append_utf8(std::string & result, uint32_t codepoint) {
    if (codepoint <= 0x7f) {
        result.push_back(static_cast<char>(codepoint));
    } else if (codepoint <= 0x7ff) {
        result.push_back(static_cast<char>(0xc0 | (codepoint >> 6)));
        result.push_back(static_cast<char>(0x80 | (codepoint & 0x3f)));
    } else if (codepoint <= 0xffff) {
        result.push_back(static_cast<char>(0xe0 | (codepoint >> 12)));
        result.push_back(static_cast<char>(0x80 | ((codepoint >> 6) & 0x3f)));
        result.push_back(static_cast<char>(0x80 | (codepoint & 0x3f)));
    } else {
        result.push_back(static_cast<char>(0xf0 | (codepoint >> 18)));
        result.push_back(static_cast<char>(0x80 | ((codepoint >> 12) & 0x3f)));
        result.push_back(static_cast<char>(0x80 | ((codepoint >> 6) & 0x3f)));
        result.push_back(static_cast<char>(0x80 | (codepoint & 0x3f)));
    }
}

std::string from_java_string(JNIEnv * env, jstring value) {
    if (value == nullptr) {
        return {};
    }
    const jchar * chars = env->GetStringChars(value, nullptr);
    if (chars == nullptr) {
        return {};
    }
    const jsize length = env->GetStringLength(value);
    std::string result;
    result.reserve(static_cast<size_t>(length) * 3);
    for (jsize i = 0; i < length; ++i) {
        uint32_t codepoint = chars[i];
        if (codepoint >= 0xd800 && codepoint <= 0xdbff && i + 1 < length) {
            const uint32_t low = chars[i + 1];
            if (low >= 0xdc00 && low <= 0xdfff) {
                codepoint = 0x10000 + ((codepoint - 0xd800) << 10) + (low - 0xdc00);
                ++i;
            } else {
                codepoint = 0xfffd;
            }
        } else if (codepoint >= 0xdc00 && codepoint <= 0xdfff) {
            codepoint = 0xfffd;
        }
        append_utf8(result, codepoint);
    }
    env->ReleaseStringChars(value, chars);
    return result;
}

size_t decode_utf8_prefix(std::string_view input, std::u16string & output) {
    size_t i = 0;
    while (i < input.size()) {
        const auto first = static_cast<uint8_t>(input[i]);
        uint32_t codepoint = 0;
        size_t width = 0;
        if (first < 0x80) {
            codepoint = first;
            width = 1;
        } else if ((first & 0xe0) == 0xc0) {
            codepoint = first & 0x1f;
            width = 2;
        } else if ((first & 0xf0) == 0xe0) {
            codepoint = first & 0x0f;
            width = 3;
        } else if ((first & 0xf8) == 0xf0) {
            codepoint = first & 0x07;
            width = 4;
        } else {
            output.push_back(u'\ufffd');
            ++i;
            continue;
        }
        if (i + width > input.size()) {
            break;
        }
        bool valid = true;
        for (size_t j = 1; j < width; ++j) {
            const auto next = static_cast<uint8_t>(input[i + j]);
            if ((next & 0xc0) != 0x80) {
                valid = false;
                break;
            }
            codepoint = (codepoint << 6) | (next & 0x3f);
        }
        if (!valid || (width == 2 && codepoint < 0x80) ||
            (width == 3 && codepoint < 0x800) ||
            (width == 4 && codepoint < 0x10000) ||
            codepoint > 0x10ffff || (codepoint >= 0xd800 && codepoint <= 0xdfff)) {
            output.push_back(u'\ufffd');
            ++i;
            continue;
        }
        if (codepoint <= 0xffff) {
            output.push_back(static_cast<char16_t>(codepoint));
        } else {
            codepoint -= 0x10000;
            output.push_back(static_cast<char16_t>(0xd800 + (codepoint >> 10)));
            output.push_back(static_cast<char16_t>(0xdc00 + (codepoint & 0x3ff)));
        }
        i += width;
    }
    return i;
}

jstring to_java_string(JNIEnv * env, const std::u16string & value) {
    return env->NewString(
        reinterpret_cast<const jchar *>(value.data()),
        static_cast<jsize>(value.size()));
}

jstring error_string(JNIEnv * env, const char * message) {
    return env->NewStringUTF(message);
}

bool emit_pending_utf8(
    JNIEnv * env,
    jobject callback,
    jmethodID callback_method,
    std::string & pending,
    bool flush) {
    std::u16string decoded;
    const size_t consumed = decode_utf8_prefix(pending, decoded);
    if (flush && consumed < pending.size()) {
        decoded.push_back(u'\ufffd');
    }
    if (consumed > 0) {
        pending.erase(0, consumed);
    }
    if (flush) {
        pending.clear();
    }
    if (decoded.empty()) {
        return true;
    }

    jstring text = to_java_string(env, decoded);
    if (text == nullptr) {
        return false;
    }
    const jboolean keep_generating = env->CallBooleanMethod(callback, callback_method, text);
    env->DeleteLocalRef(text);
    return !env->ExceptionCheck() && keep_generating == JNI_TRUE;
}

bool set_batch_tokens(
    llama_batch_ext * batch,
    const std::vector<llama_token> & tokens,
    int32_t offset,
    int32_t count) {
    llama_batch_ext_clear(batch);
    for (int32_t i = 0; i < count; ++i) {
        const int32_t index = llama_batch_ext_add_token(
            batch, 0, tokens[static_cast<size_t>(offset + i)]);
        const llama_pos position = offset + i;
        if (index < 0 ||
            !llama_batch_ext_set_pos(batch, index, &position) ||
            !llama_batch_ext_set_output_logits(batch, index, i == count - 1)) {
            return false;
        }
    }
    return true;
}

bool decode_tokens(
    ModelState * state,
    const std::vector<llama_token> & tokens,
    int32_t max_output_tokens,
    JNIEnv * env,
    jobject callback,
    jmethodID callback_method) {
    BatchGuard batch{llama_batch_ext_init(state->context)};
    if (batch.batch == nullptr) {
        return false;
    }
    for (int32_t offset = 0; offset < static_cast<int32_t>(tokens.size());) {
        const int32_t count = std::min<int32_t>(
            kBatchTokens, static_cast<int32_t>(tokens.size()) - offset);
        if (!set_batch_tokens(batch.batch, tokens, offset, count) ||
            llama_process(state->context, LLAMA_PROCESS_TYPE_DECODE, batch.batch) != 0) {
            return false;
        }
        offset += count;
    }

    SamplerGuard sampler{llama_sampler_chain_init(llama_sampler_chain_default_params())};
    if (sampler.sampler == nullptr) {
        return false;
    }
    llama_sampler_chain_add(sampler.sampler, llama_sampler_init_top_k(40));
    llama_sampler_chain_add(sampler.sampler, llama_sampler_init_top_p(0.9f, 1));
    llama_sampler_chain_add(sampler.sampler, llama_sampler_init_temp(0.7f));
    llama_sampler_chain_add(sampler.sampler, llama_sampler_init_dist(LLAMA_DEFAULT_SEED));

    std::string pending_utf8;
    std::vector<char> piece(256);
    for (int32_t generated = 0; generated < max_output_tokens; ++generated) {
        const llama_token token = llama_sampler_sample(sampler.sampler, state->context, -1);
        if (token == LLAMA_TOKEN_NULL || llama_vocab_is_eog(state->vocab, token)) {
            break;
        }
        llama_sampler_accept(sampler.sampler, token);

        int32_t piece_size = llama_token_to_piece(
            state->vocab, token, piece.data(), static_cast<int32_t>(piece.size()), 0, false);
        if (piece_size < 0) {
            piece.resize(static_cast<size_t>(-piece_size));
            piece_size = llama_token_to_piece(
                state->vocab, token, piece.data(), static_cast<int32_t>(piece.size()), 0, false);
        }
        if (piece_size < 0) {
            return false;
        }
        pending_utf8.append(piece.data(), static_cast<size_t>(piece_size));
        if (!emit_pending_utf8(env, callback, callback_method, pending_utf8, false)) {
            return false;
        }
        if (generated + 1 == max_output_tokens) {
            break;
        }

        llama_batch_ext_clear(batch.batch);
        const int32_t index = llama_batch_ext_add_token(batch.batch, 0, token);
        const llama_pos position = static_cast<llama_pos>(tokens.size()) + generated;
        if (index < 0 ||
            !llama_batch_ext_set_pos(batch.batch, index, &position) ||
            !llama_batch_ext_set_output_logits(batch.batch, index, true) ||
            llama_process(state->context, LLAMA_PROCESS_TYPE_DECODE, batch.batch) != 0) {
            return false;
        }
    }
    return emit_pending_utf8(env, callback, callback_method, pending_utf8, true);
}

}  // namespace

extern "C" JNIEXPORT jlong JNICALL
Java_com_mitra_core_inference_LlamaCppEngine_00024NativeBridge_create(
    JNIEnv * env,
    jobject,
    jstring model_path,
    jint context_tokens,
    jint threads) {
    if (model_path == nullptr || context_tokens < 512 ||
        context_tokens > kMaxContextTokens || threads < 1 || threads > 8) {
        throw_java(env, "java/lang/IllegalArgumentException", "Invalid model runtime settings");
        return 0;
    }

    std::call_once(backend_init_flag, llama_backend_init);
    const std::string path = from_java_string(env, model_path);
    if (path.empty() || env->ExceptionCheck()) {
        return 0;
    }
    auto * state = new ModelState();
    auto model_params = llama_model_default_params();
    model_params.n_gpu_layers = 0;
    state->model = llama_model_load_from_file(path.c_str(), model_params);
    if (state->model == nullptr) {
        delete state;
        throw_java(env, "java/lang/IllegalArgumentException", "Unable to load the selected GGUF model");
        return 0;
    }

    auto context_params = llama_context_default_params();
    context_params.n_ctx = static_cast<uint32_t>(context_tokens);
    context_params.n_batch = std::min<uint32_t>(kBatchTokens, context_params.n_ctx);
    context_params.n_ubatch = context_params.n_batch;
    context_params.n_threads = threads;
    context_params.n_threads_batch = threads;
    state->context = llama_init_from_model(state->model, context_params);
    if (state->context == nullptr) {
        llama_model_free(state->model);
        delete state;
        throw_java(env, "java/lang/IllegalStateException", "Unable to allocate the local model context");
        return 0;
    }
    state->vocab = llama_model_get_vocab(state->model);
    state->context_tokens = static_cast<uint32_t>(context_tokens);
    return static_cast<jlong>(reinterpret_cast<uintptr_t>(state));
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_mitra_core_inference_LlamaCppEngine_00024NativeBridge_generate(
    JNIEnv * env,
    jobject,
    jlong handle,
    jstring prompt,
    jint max_output_tokens,
    jobject callback) {
    auto * state = reinterpret_cast<ModelState *>(static_cast<uintptr_t>(handle));
    if (state == nullptr || prompt == nullptr || callback == nullptr || max_output_tokens <= 0) {
        return error_string(env, "Invalid local inference request");
    }
    const std::string prompt_utf8 = from_java_string(env, prompt);
    if (env->ExceptionCheck()) {
        return nullptr;
    }
    if (prompt_utf8.size() > static_cast<size_t>(std::numeric_limits<int32_t>::max())) {
        return error_string(env, "Prompt is too large to tokenize");
    }

    std::lock_guard<std::mutex> lock(state->mutex);
    llama_memory_clear(llama_get_memory(state->context), true);

    const size_t token_buffer_size = std::min<size_t>(
        std::max<size_t>(64, prompt_utf8.size() + 8),
        static_cast<size_t>(state->context_tokens) + 1);
    std::vector<llama_token> prompt_tokens(token_buffer_size);
    int32_t prompt_token_count = llama_tokenize(
        state->vocab,
        prompt_utf8.data(),
        static_cast<int32_t>(prompt_utf8.size()),
        prompt_tokens.data(),
        static_cast<int32_t>(prompt_tokens.size()),
        true,
        false);
    if (prompt_token_count < 0) {
        if (prompt_token_count == std::numeric_limits<int32_t>::min()) {
            return error_string(env, "Prompt token count overflow");
        }
        if (-prompt_token_count > static_cast<int32_t>(state->context_tokens)) {
            return error_string(env, "Prompt exceeds the 2,048-token context limit");
        }
        prompt_tokens.resize(static_cast<size_t>(-prompt_token_count));
        prompt_token_count = llama_tokenize(
            state->vocab,
            prompt_utf8.data(),
            static_cast<int32_t>(prompt_utf8.size()),
            prompt_tokens.data(),
            static_cast<int32_t>(prompt_tokens.size()),
            true,
            false);
    }
    if (prompt_token_count <= 0) {
        return error_string(env, "Could not tokenize the prompt");
    }
    const int32_t bounded_output = std::min<int32_t>(
        max_output_tokens,
        static_cast<int32_t>(state->context_tokens) - prompt_token_count);
    if (bounded_output <= 0) {
        return error_string(env, "Prompt exceeds the 2,048-token context limit");
    }
    prompt_tokens.resize(static_cast<size_t>(prompt_token_count));

    jclass callback_class = env->GetObjectClass(callback);
    if (callback_class == nullptr) {
        return error_string(env, "Could not access token callback");
    }
    jmethodID callback_method = env->GetMethodID(
        callback_class, "onToken", "(Ljava/lang/String;)Z");
    env->DeleteLocalRef(callback_class);
    if (callback_method == nullptr) {
        return error_string(env, "Token callback method is unavailable");
    }
    if (env->ExceptionCheck()) {
        return nullptr;
    }

    const bool success = decode_tokens(
        state,
        prompt_tokens,
        bounded_output,
        env,
        callback,
        callback_method);
    if (env->ExceptionCheck()) {
        return nullptr;
    }
    return success ? nullptr : error_string(env, "Local model decoding failed");
}

extern "C" JNIEXPORT void JNICALL
Java_com_mitra_core_inference_LlamaCppEngine_00024NativeBridge_destroy(
    JNIEnv *,
    jobject,
    jlong handle) {
    auto * state = reinterpret_cast<ModelState *>(static_cast<uintptr_t>(handle));
    if (state == nullptr) {
        return;
    }
    {
        std::lock_guard<std::mutex> lock(state->mutex);
        llama_free(state->context);
        llama_model_free(state->model);
    }
    delete state;
}
