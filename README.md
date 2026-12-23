# Mikael Autonomous AI

<p align="center">
  <img src="assets/logo.svg" alt="Logo do Mikael Autonomous AI" width="260" />
</p>

Aplicativo Android em desenvolvimento para um agente de IA com chat local, integração GitHub e ferramentas online em evolução.

## Interface

- Tela de conversa inspirada em padrões de usabilidade de assistentes móveis.
- Histórico local de conversas, criação de novo chat e seletor visual de modelo.
- Campo de mensagem com suporte a texto e seleção de arquivos.
- Navegação inferior: Conversar, Modelos, Tarefas, GitHub e Ajustes.
- Tema escuro com identidade visual própria.


## Instalação de modelos locais

A aba **Modelos** permite baixar e gerenciar modelos GGUF escolhidos pelo usuário:

- SmolLM2 360M Instruct Q4_K_M (aprox. 271 MB).
- Qwen2.5 0.5B Instruct Q4_K_M (aprox. 398 MB).
- Download pelo Android DownloadManager, com notificação e possibilidade de cancelar.
- Arquivos guardados na pasta privada externa do aplicativo; sem pedir acesso amplo aos arquivos.
- Verificação de espaço livre antes de iniciar e confirmação antes de remover.
- Seleção persistida do modelo preferido.

**Motor de inferência:** o chat foi conectado ao SDK Android Kotlin do **Onde Inference 1.7.0**, um motor pronto com runtime nativo para inferência local, carregamento GGUF e respostas por CPU. O modelo padrão do SDK é Qwen 2.5 Coder 1.5B Instruct (aprox. 941 MB), baixado pelo próprio SDK e guardado no cache interno do aplicativo. É necessário Android 8.0/API 26 ou superior. A primeira execução exige Internet e cerca de 1,25 GB livres; depois do cache, o motor pode responder offline.

**Importante:** os dois arquivos GGUF oferecidos no catálogo antigo continuam preservados e baixáveis, mas ainda não são carregados diretamente pelo SDK Onde. O motor gerencia seu próprio modelo. O desempenho do modelo 1.5B em celulares com pouca RAM pode ser limitado, especialmente no Galaxy A12; ainda é necessário testar no aparelho.

## Estado atual

- Estrutura Android nativa em Kotlin.
- Histórico e mensagens salvos localmente no dispositivo.
- O chat usa o motor local Onde Inference. O modelo é carregado quando o usuário ativa o motor ou envia a primeira mensagem.
- A seleção de arquivos mostra o nome do anexo, mas o conteúdo ainda não é transmitido a um modelo.
- Compatibilidade mínima: Android 8.0 (API 26); inclui Android 12.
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


## Configurações, GitHub e Internet

Na aba **Configurações**:
- O usuário pode salvar um GitHub Personal Access Token (PAT).
- O token é criptografado com AES-GCM e uma chave não exportável do Android Keystore; não é salvo em texto puro nas preferências.
- É possível testar a autenticação com `GET https://api.github.com/user` e remover o token localmente. Remover do app não revoga o token no GitHub.
- A opção **Permitir acesso à Internet** registra a preferência para os recursos online do agente. O app declara a permissão Android `INTERNET` e usa a conexão Wi-Fi/dados móveis do dispositivo.

**Limitação atual:** o motor local responde usando o modelo instalado. A validação do token do GitHub está implementada, mas os comandos de repositório e a pesquisa web ainda não estão conectados ao agente. Anexos também ainda não são lidos pelo modelo. Crie um PAT com o menor conjunto de permissões necessário e nunca cole o token em conversas ou issues públicas.
