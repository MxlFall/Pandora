# Pandora v0.11.0 — primeira implementação após Pesquisa Aprofundada

## Estado real
- Repositório oficial `MxlFall/Pandora`, branch `main`. Build assinado via GitHub Actions e chave permanente.
- Design visual compartilhado com Hatchable: **marrom/bege**, abas, menus, modal de compactação e visualizador mantidos.
- Nenhuma alteração visual invasiva; novas operações continuam dentro dos painéis existentes.

## O que foi implementado
### Compactação/extrair
- **Criar ZIP sem senha:** arquivos e pastas selecionados, níveis Guardar (0), Rápido (1), Standard (6) e Melhor (9).
- **Abrir ZIP:** listar nomes, tipos e tamanhos sem descompactar.
- **Descompactar ZIP:** na pasta atual, com opção de criar uma pasta para cada ZIP.
- **Segurança:** verifica caminhos de entradas, rejeita `../`, absolutos, barras reversas, nomes inválidos, symlinks de origem e tentativas de sobrescrita; prepara a extração em pasta temporária e só move para destino após terminar. Limites: 25 mil entradas, profundidade 32, arquivo de até 2 GiB e até 6 GiB de dados descompactados.
- **Não implementados nesta versão:** senha/AES, criação ou extração 7Z/RAR/TAR.GZ. As opções aparecem desativadas, sem fingir que funcionam. RAR futuramente: extração, não criação.

### Imagens
- **SVG / SVGZ:** visualização pelo mecanismo SVG da WebView como imagem isolada, zoom vetorial, com leitura GZIP limitada e rejeição de scripts, entidades e carregamento externo. Nem todos os recursos complexos de SVG são aceitos.
- **PSD / PSB:** prévia da **imagem composta** para documentos RGB/tom de cinza de 8 bits, codificação RAW ou RLE PackBits, até 6 milhões de pixels. Não exibe camadas editáveis, documentos de 16/32 bits nem PSD gigantes.
- **RPG Maker MV/MZ:** `.rpgmvp` e `.png_`, classificados como imagens no catálogo; solicita a chave de criptografia **legítima do projeto (32 hexadecimais)** antes de visualizar, sem busca de chave. A chave permanece apenas em memória do processo e o arquivo original não é alterado.
- **Visualizador geral:** mostra prévia em cache, decodifica o original antes de exibi-lo e prepara as imagens anterior e seguinte. Preserva menus, zoom, rotação e gestos do layout atual.
- **Futuro:** suporte ampliado a TIFF/RAW/JXL e PSD/PSB de alta resolução com decoders nativos sob revisão de licença e tamanho.

## Resultados técnicos da pesquisa (fontes primárias)
- **Zoom, imagens grandes:** Telephoto e Coil 3 são fortes candidatos a um visualizador nativo com subamostragem; https://saket.github.io/telephoto/zoomableimage/ e https://coil-kt.github.io/coil/getting_started/ .
- **SVG:** https://coil-kt.github.io/coil/svgs/ e https://github.com/bigbadaboom/androidsvg .
- **PSD/PSB:** https://www.adobe.com/devnet-apps/photoshop/fileformatashtml/ ; renderização completa futura via ImageMagick/libvips com NDK, https://github.com/libvips/libvips .
- **RAW e JPEG XL:** https://www.libraw.org/docs e https://github.com/libjxl/libjxl .
- **Arquivos compactados:** https://github.com/srikanth-lingala/zip4j para ZIP AES, https://commons.apache.org/proper/commons-compress/ para TAR/GZIP/7z, https://github.com/junrar/junrar para extração RAR; revisar versão e licença antes da integração.
- **Segurança da extração:** https://cheatsheetseries.owasp.org/cheatsheets/Path_Traversal_Prevention_Cheat_Sheet.html .

## Critérios de aceite
1. Instalar o APK assinado sobre a versão anterior, **sem desinstalar**.
2. Abrir pasta de teste, marcar imagens, Compactar → ZIP → OK, confirmar que arquivo foi criado e conteúdo permanece.
3. Abrir o ZIP pelo Explorador, verificar conteúdo real, extrair na pasta atual ou em subpasta. Conflitos não podem sobrescrever dados.
4. ZIP contendo `../`, absoluta, nomes duplicados ou enormes deve falhar sem contaminar diretórios externos.
5. Abrir SVG e SVGZ normais em tela cheia, testar pinça, arrasto e troca de imagem.
6. Abrir PSD simples RGB 8-bit e versão RLE; validar que é a composição final, sem editar camadas.
7. Abrir um `.rpgmvp` criado pelo próprio usuário com chave autorizada: chave correta renderiza a imagem, chave incorreta mostra erro, originais intactos.
8. Comparar velocidade e uso de memória em aparelho Android 10+.
9. Se o código compilar, passar pelos testes Android Debug e Release, confirmar assinatura e artefato antes de anunciar a versão.

## Pendências após este corte
Implementar ZIP AES, TAR/GZIP, 7z e RAR com bibliotecas validadas, progresso e cancelamento; visualizar RAW/TIFF/JXL sem consumir memória excessiva; reconstrução nativa de zoom e subamostragem conforme pesquisa. As demais famílias do catálogo de 279 extensões identificadas não têm automaticamente visualizador interno.
