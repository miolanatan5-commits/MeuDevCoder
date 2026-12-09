# Avisos de licença de terceiros

Este aplicativo usa as seguintes bibliotecas de terceiros. Cada uma
mantém a sua própria licença — elas NÃO foram relicenciadas como GPL.

## llama.cpp

- Projeto: https://github.com/ggerganov/llama.cpp
- Versão usada: v1.1.1 (commit 1579b02545274244eb159d204218d8dfab37baf0)
- Licença: MIT License, Copyright (c) 2023-2026 The ggml authors

```
MIT License

Copyright (c) 2023-2026 The ggml authors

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
```

O código-fonte do llama.cpp NÃO está incluído no ZIP de fontes deste
aplicativo. Para compilar, baixe-o separadamente:

```sh
git clone --depth 1 --branch v1.1.1 https://github.com/ggerganov/llama.cpp.git llama.cpp
```

## AndroidX / Jetpack Compose / Kotlin

- Bibliotecas do Android Jetpack e do Kotlin, licenciadas sob a
  Apache License 2.0. Obtidas dos repositórios Google Maven e Maven
  Central durante a compilação; não são redistribuídas aqui.
