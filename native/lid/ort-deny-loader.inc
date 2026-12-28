/*
ONNX Runtime 1.22.0 interface attribution. The local overrides disable dynamic loading.
https://github.com/microsoft/onnxruntime/tree/f217402897f40ebba457e2421bc0a4702771968e

MIT License

Copyright (c) Microsoft Corporation

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.

*/

  // The offline Android CPU build has no plugin or global symbol lookup capability.
  common::Status LoadDynamicLibrary(const PathString&, bool, void** handle) const override {
    if (handle) *handle = nullptr;
    return common::Status(common::ONNXRUNTIME, common::NOT_IMPLEMENTED, "Dynamic libraries disabled");
  }

  common::Status UnloadDynamicLibrary(void*) const override {
    return common::Status(common::ONNXRUNTIME, common::NOT_IMPLEMENTED, "Dynamic libraries disabled");
  }

  common::Status GetSymbolFromLibrary(void*, const std::string&, void** symbol) const override {
    if (symbol) *symbol = nullptr;
    return common::Status(common::ONNXRUNTIME, common::NOT_IMPLEMENTED, "Dynamic symbol lookup disabled");
  }
