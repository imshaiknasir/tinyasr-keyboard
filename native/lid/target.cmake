if(NOT ANDROID)
  return()
endif()
  add_library(hexlid SHARED "${CMAKE_CURRENT_LIST_DIR}/classifier.cc")
  target_sources(onnxruntime_providers PRIVATE "${ONNXRUNTIME_ROOT}/contrib_ops/cpu/fused_activation.cc")
  target_compile_options(hexlid PRIVATE -fexceptions -funwind-tables)
  target_link_options(hexlid PRIVATE -Wl,--exclude-libs,ALL -Wl,--gc-sections -Wl,-z,max-page-size=16384)
  target_link_libraries(hexlid PRIVATE log android)
target_include_directories(hexlid PRIVATE "${ONNXRUNTIME_INCLUDE_DIR}/core/session")
target_link_libraries(hexlid PRIVATE onnxruntime_session ${onnxruntime_INTERNAL_PROVIDER_LIBRARIES}
  onnxruntime_optimizer onnxruntime_providers onnxruntime_lora onnxruntime_framework
  onnxruntime_graph onnxruntime_util ${ONNXRUNTIME_MLAS_LIBS} onnxruntime_common
  onnxruntime_flatbuffers ${onnxruntime_EXTERNAL_LIBRARIES})
