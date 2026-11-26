# Pandora

Pandora é um aplicativo Android nativo para gerenciamento universal de arquivos, com foco em privacidade, desempenho e funcionamento offline.

## Princípios
- **Um único aplicativo completo:** sem versão Lite.
- **Offline first:** os recursos locais não dependem de servidores.
- **Arquitetura modular:** leitores e conversores serão adicionados gradualmente, sem manter todos ativos.
- **Arquivos preservados:** conversões criarão cópias por padrão.
- **Android 10+** (API 29).

## Estado atual
**Fase 01 — Fundação Android.** Esta versão contém a estrutura de um aplicativo instalável e a interface inicial; os recursos avançados ainda **não** estão implementados.

### Desenvolvimento
- Kotlin + Jetpack Compose
- Gradle com Android Gradle Plugin 8.7.3 e Kotlin 2.0.21
- Java 17
- `compileSdk = 35`, `minSdk = 29`, `targetSdk = 35`
- GitHub Actions: geração de APK debug para testes

### Como obter o APK
Abra **Actions → Android Debug APK**. Após uma execução bem-sucedida, abra o run e baixe o artefato **Pandora-debug-apk**. O artefato é um ZIP que contém o APK debug.

> A primeira compilação deve ser validada pelo GitHub Actions. Não distribua uma versão debug como lançamento oficial.

## Próximos passos
1. Verificar a compilação e instalar o APK em um dispositivo de teste.
2. Implementar navegação e acesso seguro ao armazenamento.
3. Adicionar explorador e operações de arquivo.
4. Integrar galeria, biblioteca, música, conversor e ferramentas em etapas.

Veja [docs/ARQUITETURA.md](docs/ARQUITETURA.md) e [docs/ROADMAP.md](docs/ROADMAP.md).
