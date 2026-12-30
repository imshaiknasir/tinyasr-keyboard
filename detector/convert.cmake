add_executable(hexlid "${CMAKE_CURRENT_LIST_DIR}/convert.cc")
target_include_directories(hexlid PRIVATE "${ONNXRUNTIME_INCLUDE_DIR}/core/session")
target_link_libraries(hexlid PRIVATE onnxruntime_session ${onnxruntime_INTERNAL_PROVIDER_LIBRARIES}
  onnxruntime_optimizer onnxruntime_providers onnxruntime_lora onnxruntime_framework
  onnxruntime_graph onnxruntime_util ${ONNXRUNTIME_MLAS_LIBS} onnxruntime_common
  onnxruntime_flatbuffers ${onnxruntime_EXTERNAL_LIBRARIES})
