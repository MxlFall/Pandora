# Pandora 0.43 — etapa 3: Compactados e contêineres

## Correção encontrada
O módulo Compactados exibia extração direta apenas para ZIP e rejeitava no bridge qualquer outro formato, mesmo quando já existia leitor interno (ISO, RPA, RAR, 7Z etc.). Agora abertura, seleção, extração completa e parcial, navegação de contêineres internos e atalho do módulo reconhecem os mesmos formatos efetivamente suportados. A extração usa a preparação e publicação transacional já existente; por padrão o original fica intacto e colisões não são sobrescritas.

## Formatos e organização
- ISO 9660/Joliet: leitura por setor, menor pressão de memória e suporte a arquivos multi-extent; Rock Ridge em ISO não comprimida continua pelo libarchive nativo.
- CSO CISO v1: leitura aleatória de blocos DEFLATE ou crus, alinhamento e índice validados; sem descompactar a imagem inteira em cache. Não suporta CSO v2, ZSO ou CSO Rock Ridge.
- PBP (EBOOT): exposição das seções não vazias PARAM.SFO, ICON0.PNG, ICON1.PMF, PIC0.PNG, PIC1.PNG, SND0.AT3, DATA.PSP e DATA.PSAR, com offsets validados. DATA.PSP/PSAR são extraídos como bytes originais, não são executados, descriptografados ou interpretados como ISO.
- RPA 2.0 e 3.0: extração de dados sem executar pickle; teste adicional com múltiplos fragmentos, prefixo opcional e rejeição de caminhos/offsets inválidos. Não suporta todas as variantes RPA.
- JAR/WAR read-only (ZIP com verificação CRC), LZMA e TAR.LZMA/TLZ usando o motor XZ existente. Limite de memória do descompressor: 64 MiB.
- Mantidos ZIP, RAR4/5, 7Z, TAR, GZ, BZ2, XZ e quadrinhos compactados. Categorias úteis em Compactados: ZIP, RAR, 7Z, TAR, Discos/PSP, Ren'Py, Outros. Formatos sem motor interno não exibem falsa extração.
- Extração completa do módulo em Documents/Pandora/Compactados/<nome>; sufixos TAR compostos removidos corretamente. Extração por seleção continua disponível no Explorador e dentro dos contêineres. Cartão SD usa a rota SAF existente.
- Abrir pelo Android reconhece os formatos novos quando o provedor fornece nome/MIME compatível. A abertura por URI externa continua limitada a 512 MiB; imagens maiores devem ser abertas diretamente pelo Explorador do Pandora.

## Limites
Nenhum APK assinado intermediário. UDF-only, CHD, ZSO, CSO v2 e formatos reconhecidos mas sem descompressor interno (ex.: CAB, LHA, ZST) não são anunciados como compatíveis. Não há escrita em RPA, ISO, CSO, PBP, JAR/WAR. Os limites de extração e segurança existentes se mantêm (2 GiB por entrada, 6 GiB por seleção, contêineres internos materializados até 512 MiB).

## Validação
Testes locais JS e Java: ISO, multi-extent, CSO misto com alinhamento, PBP, RPA 2/3 e rejeição de entradas inválidas. Foram acrescentados testes instrumentados de listagem, materialização, extração parcial e completa, comparação de bytes, preservação dos originais, colisões e falha sem publicação. As fixtures são sintéticas e a ISO convencional é construída no CI; nenhum jogo ou arquivo de terceiros foi usado. A matriz API 29/35 também executa Biblioteca, Música e as prévias PSP PMF/AT3 já existentes.

### Resultado verificado
- Commit de implementação: `bb7e6465c04543751c4bfa097895551ee8a60257`.
- Reconstruction Checks: aprovado — https://github.com/MxlFall/Pandora/actions/runs/52357021753
- Android 10 (API 29) e Android 15 (API 35): ambos aprovados, logs `OK (9 tests)` por API, incluindo abertura/extração integral e parcial de 12 amostras, colisões, CSO inválido e prévias PSP. Biblioteca e Música também passaram — https://github.com/MxlFall/Pandora/actions/runs/52357021736
- Pendente: arquivos particulares do usuário, teste visual no Moto E7, volumes grandes e escrita física no cartão SD por SAF. Nenhum APK assinado intermediário.
