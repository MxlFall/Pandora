# Assinatura permanente do Pandora — Procedimento único

**Não publicar nenhum dos valores ou a chave JKS no repositório.**

## O que já está configurado
- \`app/build.gradle.kts\` reconhece uma assinatura de release por variáveis de ambiente.
- \`.github/workflows/android-release.yml\` cria o APK de release assinado, quando os 4 segredos estão presentes.
- O pacote de assinatura foi entregue separadamente ao proprietário do aplicativo. **Não faz parte do repositório.**
- Identificador oficial: \`com.mxlfall.pandora\`.
- Versão deste marco: \`versionCode = 4\`, \`versionName = 0.4.0\`.

## Configurar no GitHub (uma vez)
1. Extraia o pacote privado \`Pandora-assinatura-privada.zip\` fornecido ao proprietário.
2. Faça backup seguro de \`Pandora-release-key.jks\` e de \`GitHub-Secrets.txt\` fora do GitHub.
3. Abra [Settings → Secrets and variables → Actions](https://github.com/MxlFall/Pandora/settings/secrets/actions).
4. Em **Repository secrets**, crie quatro segredos, usando os pares nome/valor do arquivo \`GitHub-Secrets.txt\`:
   - \`PANDORA_KEYSTORE_BASE64\` (texto Base64 completo da chave)
   - \`PANDORA_STORE_PASSWORD\`
   - \`PANDORA_KEY_ALIAS\`
   - \`PANDORA_KEY_PASSWORD\`
5. Abra [Actions → Pandora Signed Release](https://github.com/MxlFall/Pandora/actions/workflows/android-release.yml), escolha **Run workflow**.
6. Após sucesso, baixe o artefato \`Pandora-signed-release\`, extraia o ZIP e instale \`app-release.apk\`.

## Atualizações sem apagar dados
Para instalar uma atualização por cima da versão anterior, todas as condições abaixo precisam valer:
- Mesmo \`applicationId\` (\`com.mxlfall.pandora\`).
- **Mesma chave de assinatura** de todas as versões release.
- \`versionCode\` de versão posterior maior.
- Android permitir instalação pela origem escolhida.
- Ausência de incompatibilidades próprias do sistema Android.

As versões debug de GitHub Actions usadas no início foram assinadas com chaves de desenvolvimento **diferentes**. A transição para a primeira versão release assinada poderá exigir **uma única desinstalação** do APK debug. Isso pode remover dados privados do app. Salve dados importantes antes de trocar. Os arquivos pessoais do armazenamento compartilhado não devem ser apagados por essa troca, mas confirme seu backup.

## Segurança
- Nunca comitar \`*.jks\`, \`*.keystore\`, senhas ou \`GitHub-Secrets.txt\`.
- Nunca colocar as senhas em issues, comentários, capturas de tela ou logs.
- Não perder a chave: a ausência dela impede atualizações transparentes no mesmo pacote.
- Se um segredo vazar, reavaliar a segurança e a cadeia de distribuição.
- O workflow de debug continua para testes, mas não substitui as versões release assinadas.

## Estado de implantação
**Workflow configurado, assinatura pendente de cadastrar os segredos.** O acesso do conector GitHub atual não permite cadastrar os segredos em nome do proprietário.
