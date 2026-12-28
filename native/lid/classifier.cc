#include "onnxruntime_cxx_api.h"
#include <algorithm>
#include <cmath>
#include <vector>

namespace {
Ort::SessionOptions options() {
  Ort::SessionOptions o;
  o.SetIntraOpNumThreads(1).SetInterOpNumThreads(1)
    .SetGraphOptimizationLevel(GraphOptimizationLevel::ORT_DISABLE_ALL);
  o.DisableMemPattern();
  return o;
}
std::vector<float> classify(Ort::Session& session, const int16_t* pcm, size_t n) {
  if (n < 16000 || n > 64000) throw std::invalid_argument("window");
  std::vector<float> data(n);
  for (size_t i=0;i<n;i++) data[i]=pcm[i]/32768.f;
  int64_t dims[]={1,static_cast<int64_t>(n)};
  auto mem=Ort::MemoryInfo::CreateCpu(OrtArenaAllocator,OrtMemTypeDefault);
  auto input=Ort::Value::CreateTensor<float>(mem,data.data(),n,dims,2);
  const char* inputs[]={"input"};
  const char* outputs[]={"output"};
  auto out=session.Run(Ort::RunOptions{nullptr},inputs,&input,1,outputs,1);
  std::fill(data.begin(),data.end(),0.f);
  if(out.at(0).GetTensorTypeAndShapeInfo().GetShape()!=std::vector<int64_t>{1,95})
    throw std::runtime_error("shape");
  auto logits=out[0].GetTensorData<float>();
  float peak=*std::max_element(logits,logits+95);
  std::vector<float> scores(95);
  double sum=0;
  for(int i=0;i<95;i++) sum+=(scores[i]=std::exp(logits[i]-peak));
  if(!std::isfinite(sum) || sum<1) throw std::runtime_error("invalid");
  for(auto& p:scores) p/=sum;
  return scores;
}
}
#ifdef __ANDROID__
#include <jni.h>
extern "C" JNIEXPORT jfloatArray JNICALL
Java_ly_anoma_hex_speech_LocalDetector_predict(JNIEnv* e,jobject,jobject model,jshortArray audio) {
  try {
    auto bytes=e->GetDirectBufferAddress(model);
    auto size=e->GetDirectBufferCapacity(model);
    if(!bytes || size<=0 || size>24000000 || e->GetArrayLength(audio)!=32000) return nullptr;
    static Ort::Env env(ORT_LOGGING_LEVEL_FATAL,"lid");
    static Ort::Session session(env,bytes,size,options());
    std::vector<int16_t> samples(32000);
    e->GetShortArrayRegion(audio,0,32000,samples.data());
    if(e->ExceptionCheck()) return nullptr;
    auto scores=classify(session,samples.data(),samples.size());
    std::fill(samples.begin(),samples.end(),0);
    auto result=e->NewFloatArray(95);
    if(result) e->SetFloatArrayRegion(result,0,95,scores.data());
    return result;
  } catch(...) { return nullptr; }
}
#endif
