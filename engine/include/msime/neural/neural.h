#pragma once

#include "msime/capi.h"

#ifdef __cplusplus
extern "C" {
#endif

typedef struct MsimeNeuralModel MsimeNeuralModel;
typedef struct MsimeNeuralJob MsimeNeuralJob;

MsimeNeuralModel *msime_neural_open(const char *path);
void msime_neural_free(MsimeNeuralModel *model);

MsimeNeuralJob *msime_neural_prepare(MsimeSession *session, int choose_sentence, int rerank_words);
void msime_neural_job_free(MsimeNeuralJob *job);
void msime_neural_job_cancel(MsimeNeuralJob *job);
void msime_neural_run(MsimeNeuralModel *model, MsimeNeuralJob *job, const char *context);
int msime_neural_apply(MsimeSession *session, const MsimeNeuralJob *job);

#ifdef __cplusplus
}
#endif
