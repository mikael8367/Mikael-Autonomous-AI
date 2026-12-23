# Mikael Autonomous AI

<p align="center">
  <img src="assets/logo.svg" alt="Logo do Mikael Autonomous AI" width="260" />
</p>

Aplicativo Android em desenvolvimento para um agente de IA com suporte futuro a tarefas autônomas, GitHub e modelos locais.

## Identidade visual

- Logo vetorial do projeto: [assets/logo.svg](assets/logo.svg).
- Ícone Android adaptativo (Android 8+) com fallback vetorial para versões anteriores.
- Paleta: azul-marinho, ciano e violeta.

## Estado atual

- Estrutura Android nativa em Kotlin.
- Interface inicial com navegação inferior: Início, Tarefas, GitHub e Configurações.
- Aba selecionada preservada durante recriações da Activity.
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

## Próximas etapas

Implementar os módulos de agente, tarefas, integração GitHub, provedores de IA e inferência local. Nenhuma chave ou token deve ser armazenado no código-fonte.
