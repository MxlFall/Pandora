# Correção do compactador/descompactador — bloco inicial

Sem alteração de versionCode/Name e sem geração de APK. A branch de correções
tem validação separada (JavaScript e testes unitários, sem assemble ou assinatura).

## Causas diagnosticadas
- O adaptador Android abria diretamente apenas `.zip`; a ação Extrair bloqueava
  qualquer outra extensão, mesmo quando o catálogo a classificava como compactada.
- A lista de conteúdo ZIP mostrava apenas Fechar, não tinha uma ação de extração.
- O explorador clássico mostrava um botão de compactação não implementado.
- A escrita ZIP iniciava o temporário antes de percorrer as fontes e não
  rejeitava destino dentro de uma pasta selecionada. Tamanho do arquivo podia
  mudar durante a cópia.
- A remoção de apenas uma extensão deixava `.tar` no destino para TAR.GZ.

## Mudanças
- Leitor local Android libarchive-android 1.1.6, usando cabeçalhos e dados
  reais de ZIP, RAR (incluindo RAR5), 7Z, TAR/TAR.GZ/TAR.BZ2/TAR.XZ,
  GZ/BZ2/XZ/ZST/ZSTD/LZ/LZMA, LHA/LZH/CAB e contêineres ZIP JAR/WAR.
  A extensão não basta: validação do formato efetivamente detectado.
- Compactação ZIP, 7Z e TAR.GZ sem senha; RAR somente leitura/extração.
- Senha fornecida para ZIP de leitura; depende dos métodos de criptografia
  suportados pelo libarchive. RAR/7Z criptografados, ARJ, multipartes e outros
  métodos não suportados não devem ser anunciados como funcionais.
- Extração no diretório de origem com a opção de subpasta individual ou
  diretamente na pasta. Modo seleção e visualização usam o mesmo backend.
- Limites preservados: até 100 arquivos por seleção de extração, 25 mil
  entradas, profundidade 32, 2 GiB por entrada e 6 GiB de dados totais.
  Arquivos grandes acima desses limites devem exibir erro, não sucesso falso.
- Recusa entradas maliciosas, links, nomes repetidos e colisões com o destino;
  área temporária removida em falha normal; arquivos originais não são removidos.
  A exibição lista as primeiras 500 entradas; extrair extrai todas as permitidas.
- Aviso de processamento, mensagem específica, seleção mantida para retry
  quando a operação falha. O explorador clássico usa o mesmo mecanismo.

## Validação
- `node scripts/test-archive-adapter.cjs`: requisições reais do adaptador para
  RAR, abertura + extração, propagação de senha ZIP e falha.
- `gradle :app:testDebugUnitTest`: testes JVM de política, nomes e escrita ZIP
  (não gera APK).
- Quando a próxima etapa autorizar a instalação de uma compilação de teste,
  executar `PandoraNativeArchiveTest` em Android (ARM64, idealmente ARMv7 e
  Android com páginas de 16 KiB). RAR4/RAR5 reais, RAR5 com dados comprimidos,
  ZIP/7Z/TAR.GZ round-trip, corrupção, path traversal, links e colisões.
- Checklist no telefone: toque normal e seleção longa, múltiplos arquivos,
  mesma pasta/subpastas, Unicode, pasta vazia, senha ZIP correta/incorreta,
  cartão SD, armazenamento sem espaço/permissão, arquivo original intacto.
  Conferir métodos RAR não suportados (incluindo variantes solid/multi-volume)
  e arquivos acima dos limites. Não afirmar compatibilidade universal até
  passar a validação no dispositivo.

## Fixtures de teste
Os vetores históricos `test_read_format_rar_windows.rar.uu`,
`test_read_format_rar.rar.uu`, `test_read_format_rar5_stored.rar.uu` e
`test_read_format_rar5_compressed.rar.uu` vêm do projeto
[libarchive](https://github.com/libarchive/libarchive/tree/master/libarchive/test),
e foram decodificados para Base64 dentro do teste Android.

Copyright (c) 2003-2007 Tim Kientzle
Copyright (c) 2011 Andres Mejia
Copyright (c) 2011-2012 Michihiro NAKAJIMA
Copyright (c) 2026 Eduard Zateev
Copyright (c) 2018 Grzegorz Antoniak
All rights reserved.

Redistribution and use in source and binary forms, with or without
modification, are permitted provided that the following conditions are met:
1. Redistributions of source code must retain the above copyright
   notice, this list of conditions and the following disclaimer.
2. Redistributions in binary form must reproduce the above copyright
   notice, this list of conditions and the following disclaimer in the
   documentation and/or other materials provided with the distribution.

THIS SOFTWARE IS PROVIDED BY THE AUTHOR(S) ``AS IS'' AND ANY EXPRESS OR
IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED WARRANTIES
OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE DISCLAIMED.
IN NO EVENT SHALL THE AUTHOR(S) BE LIABLE FOR ANY DIRECT, INDIRECT,
INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT
NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE,
DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY
THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT
(INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF
THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
