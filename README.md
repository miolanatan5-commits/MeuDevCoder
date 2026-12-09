# MeuDevCoder — assistente de programação offline no celular

Aplicativo Android (Kotlin + Jetpack Compose) que roda o modelo
**MeuDevCoder 0.5B** — Qwen2.5-Coder-0.5B-Instruct com LoRA treinado por
Natan, quantizado em Q4_K_M — **100% offline no celular**, usando
[llama.cpp](https://github.com/ggerganov/llama.cpp).

- O modelo responde perguntas de programação em português, com código e
  explicações curtas.
- System prompt: "Você é um assistente especialista em programação.
  Responda com código correto e explicações curtas."
- Temperatura padrão 0,2 e máximo de 300 tokens por resposta (ajustáveis
  na tela de configurações do app).
- Contexto de 2048 tokens, 4 threads, mmap (pouca RAM — pensado para o
  Samsung Galaxy A31, 4 GB de RAM, 2020).
- Mostra a velocidade em tokens por segundo e tem botão para parar a
  geração.
- Acessibilidade para leitor de tela (Jieshuo / TalkBack): todos os
  campos e botões têm rótulos claros, ordem de foco lógica, status
  anunciado (live region) e botão "Ler resposta em voz alta" (TTS).

## O modelo NÃO vai dentro do APK

O arquivo `MeuDevCoder_0.5B-Q4_K_M.gguf` tem 380 MB e **não** é
embutido no aplicativo. Na primeira vez que abrir o app:

1. Baixe o arquivo `MeuDevCoder_0.5B-Q4_K_M.gguf` do Google Drive
   (pasta MeusModelosGGUF) para o celular.
2. Abra o MeuDevCoder e toque em **"Escolher arquivo do modelo"**;
   selecione o arquivo `.gguf` baixado.
3. Toque em **"Carregar modelo"** e aguarde. O aplicativo copia o
   arquivo para o armazenamento interno e guarda o caminho — nas
   próximas vezes basta tocar em "Carregar modelo".
4. Digite a pergunta e toque em **"Enviar pergunta"**.

Para remover o modelo do aplicativo: Configurações →
"Remover modelo do aplicativo".

## Como compilar (para desenvolvedores)

Requisitos: JDK 17, Android SDK com `platforms;android-34`,
`build-tools;34.0.0` e NDK 28.1.13356709.

```sh
./gradlew assembleDebug
```

O APK de debug sai em `app/build/outputs/apk/debug/`. Não há chave de
assinatura: o APK de debug instala direto no celular.

Notas do ambiente de compilação:

- `gradle.properties` usa `org.gradle.jvmargs` com pouca memória
  (`-Xmx1024m`) e `-Djava.net.preferIPv4Stack=true`. Essa última opção
  é obrigatória nesta VM: sem ela o JVM abre o socket do daemon do
  Gradle como IPv6 mapeado (`::ffff:127.0.0.1`) e o filtro de saída da
  sandbox intercepta a conexão ("Other TCP connections is turned
  off"). Com IPv4 forçado, a comunicação com o daemon funciona.
- `local.properties` (não vai para o repositório) aponta para o SDK,
  o NDK e o CMake do sistema (`cmake.dir=/usr`, CMake 3.28.3).
- O `gradle-wrapper.properties` usa `validateDistributionUrl=false`
  porque a verificação da URL de distribuição falha atrás do proxy.

## Biblioteca nativa (llama.cpp)

- **llama.cpp v1.1.1** (tag, commit
  `1579b02545274244eb159d204218d8dfab37baf0`), clonado em `llama.cpp/`
  na raiz do projeto (não incluído no ZIP de fontes — baixe com
  `git clone --depth 1 --branch v1.1.1 https://github.com/ggerganov/llama.cpp.git llama.cpp`).
- Compilado pelo Gradle (`externalNativeBuild` + CMake) para
  `arm64-v8a`, Release, com o NDK 28.1.13356709:
  `BUILD_SHARED_LIBS=OFF`, `GGML_CPU_KLEIDIAI=ON`,
  `GGML_OPENMP=ON`, sem ferramentas/exemplos/servidor.
- A ponte JNI está em `app/src/main/cpp/llama_jni.cpp` e segue o
  exemplo `examples/simple-chat` do llama.cpp v1.1.1 (API
  `llama_batch_ext` + `llama_process`): aplica o chat template do
  próprio modelo (Qwen), gera token a token com streaming para a tela
  e aceita interrupção.
- A biblioteca final é `libmeudevcoder.so` (JNI) ligada
  estaticamente ao `libllama`.

## Arquivos importantes

- `app/src/main/java/com/natam/meudevcoder/MainActivity.kt` — tela de chat (Compose)
- `app/src/main/java/com/natam/meudevcoder/ChatViewModel.kt` — estado, importação do modelo, TTS
- `app/src/main/java/com/natam/meudevcoder/LlamaEngine.kt` — ponte JNI (Kotlin)
- `app/src/main/cpp/llama_jni.cpp` — ponte JNI (C++)
- `app/src/main/cpp/CMakeLists.txt` — compilação nativa
- `../meudevcoder-treino-colab.py` — script de treino do modelo no Colab (fora deste projeto)

## Licença

O código deste aplicativo (Kotlin, C++ da ponte JNI, Gradle e CMake)
é licenciado sob a **GNU General Public License v3.0 ou posterior
(GPL-3.0-or-later)**. Veja o arquivo [LICENSE](LICENSE) com o texto
completo. Ao publicar o repositório no GitHub, use a licença GPL-3.0.

**Atenção:** o llama.cpp, usado como biblioteca nativa, **continua
sob a licença MIT** (Copyright (c) 2023-2026 The ggml authors) e NÃO
foi relicenciado como GPL. A atribuição MIT dele está em
[THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md). O modelo
MeuDevCoder_0.5B-Q4_K_M.gguf também não faz parte do código e não é
distribuído com o aplicativo.

## Status do teste

O APK foi compilado e o GGUF foi verificado (cabeçalho GGUF v3, 290
tensores, 397.807.616 bytes, MD5 `b0ce179344f5d4714473922aff409074`),
mas a inferência **não foi testada em um telefone real** — só em
máquina virtual, onde não há Android. O primeiro teste real deve ser
feito no Galaxy A31: instalar o APK de debug, baixar o `.gguf` para o
celular, importar no app e perguntar, por exemplo, "Escreva uma
função em Python que verifica se uma string é um palíndromo."
