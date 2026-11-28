# Pandora 0.16.6 — desempenho e identidade visual

Base: última compilação assinada bem-sucedida 0.16.5, run 46100863821, commit 5909688358c806433b2f67d7ec22668a64518c9c (feat/native-media-v014). VersionCode 37. Mesmo applicationId e configuração de assinatura.

## Regra permanente de lançamento
- Antes de alterar código, localizar a última execução **Pandora Signed Release** bem-sucedida, verificar branch, SHA, versionName e versionCode.
- Trabalhar a partir da branch ativa de release, nunca assumir que main é a mais recente.
- Entregar apenas APK release assinado com a chave existente; não distribuir debug como atualização.
- Confirmar testes, apksigner e artefato do commit correto antes de anunciar download. Não baixar numeração nem substituir funcionalidades existentes.

## Alterações
- ZIP: diretórios virtuais, subpastas implícitas, páginas de 100 itens, prévias de texto UTF-8 (128 KiB) e imagens raster (entrada até 8 MiB, prévia reduzida), sem extração integral.
- Índice limitado por quantidade de itens e comprimento de caminhos. Leitor em executor separado, com reserva de caminho para não competir com mutações do ZIP. Sem alterar o gerenciador de tarefas 0.16.5.
- Movimentação direta de arquivos regulares no mesmo filesystem quando disponível; fallback verificado e SAF preservados.
- Identidade: vetor monocromático adaptado do ícone de baú enviado pelo usuário, fundo creme escolhido para contraste, adaptive icon e splash Android.

## Validação de dispositivo
- Abrir ZIP grande, navegar mais de 500 entradas, pastas vazias e implícitas; conferir prévias e fechar durante carregamento.
- Abrir ZIP durante transferência independente; testar conflito no mesmo ZIP.
- Mover arquivo grande no mesmo volume e entre volumes, conferir integridade, conflito e cancelamento.
- Regressão: DOCX, EPUB, FB2, Media3, ocultação por módulo, SD/SAF, tarefas simultâneas, preferências.
- Instalar sobre 0.16.5 assinada e verificar launcher e splash em Android 10 e Android 12+.
- Edição interna de ZIP, extração seletiva e visualizadores de outros tipos dentro de ZIP não incluídos nesta etapa.
