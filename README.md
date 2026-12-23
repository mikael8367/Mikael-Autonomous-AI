# Mikael Autonomous AI

<p align="center">
  <img src="assets/logo.svg" alt="Logo do Mikael Autonomous AI" width="260" />
</p>

Aplicativo Android em desenvolvimento para um agente de IA com suporte futuro a tarefas autônomas, GitHub e modelos locais.

## Interface

- Tela de conversa inspirada em padrões de usabilidade de assistentes móveis.
- Histórico local de conversas, criação de novo chat e seletor visual de modelo.
- Campo de mensagem com suporte a texto e seleção de arquivos.
- Navegação inferior: Conversar, Tarefas, GitHub e Ajustes.
- Tema escuro com identidade visual própria.


## Instalação de modelos locais

A aba **Modelos** permite baixar e gerenciar modelos GGUF escolhidos pelo usuário:

- SmolLM2 360M Instruct Q4_K_M (aprox. 271 MB).
- Qwen2.5 0.5B Instruct Q4_K_M (aprox. 398 MB).
- Download pelo Android DownloadManager, com notificação e possibilidade de cancelar.
- Arquivos guardados na pasta privada externa do aplicativo; sem pedir acesso amplo aos arquivos.
- Verificação de espaço livre antes de iniciar e confirmação antes de remover.
- Seleção persistida do modelo preferido.

**Limitação importante:** esta etapa instala e organiza os arquivos GGUF. Ela ainda não integra o motor nativo llama.cpp, portanto selecionar um modelo não significa que o chat já executa inferência offline. A integração do motor será uma etapa separada. Os tamanhos são aproximados e podem variar conforme o arquivo servido pelo repositório.

## Estado atual

- Estrutura Android nativa em Kotlin.
- Histórico e mensagens salvos localmente no dispositivo.
- As mensagens ainda não são enviadas a um modelo de IA; a integração de provedores está pendente.
- A seleção de arquivos mostra o nome do anexo, mas o conteúdo ainda não é transmitido a um modelo.
- Compatibilidade mínima: Android 6.0 (API 23); inclui Android 12.
- Testes unitários para validar os limites de navegação.
- GitHub Actions instala o Android SDK API 35, executa os testes, compila o APK de depuração e publica o artefato.

## Gerar e baixar o APK

O workflow **Android APK** executa em cada push na branch main. Também pode ser iniciado manualmente em **Actions → Android APK → Run workflow**.

Quando terminar:
1. Abra a execução mais recente.
2. Na seção **Artifacts**, baixe **Mikael-Autonomous-AI-debug**.
3. Extraia o ZIP para obter o arquivo app-debug.apk.

O resultado é um APK de depuração, não uma versão assinada para distribuição.

## Compilação local

Requer JDK 17, Android SDK API 35, Build Tools 35.0.0 e Gradle 8.9:

    gradle :app:assembleDebug

Para executar os testes unitários:

    gradle :app:testDebugUnitTest

O repositório ainda não inclui Gradle Wrapper; por isso, a compilação local requer Gradle instalado. O workflow do GitHub instala Gradle 8.9 automaticamente.
