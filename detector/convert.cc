#include "onnxruntime_cxx_api.h"
#include <iostream>
int main(int argc, char **argv) try {
  if (argc != 3) return 2;
  Ort::Env env(ORT_LOGGING_LEVEL_ERROR, "eval");
  Ort::SessionOptions o;
  o.SetIntraOpNumThreads(1).SetInterOpNumThreads(1)
   .SetGraphOptimizationLevel(GraphOptimizationLevel::ORT_DISABLE_ALL);
  o.DisableMemPattern();
  o.SetOptimizedModelFilePath(argv[2]);
  Ort::Session session(env, argv[1], o);
  return 0;
} catch (const std::exception& e) { std::cerr << e.what() << '\n'; return 1; }
