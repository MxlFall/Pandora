# Pandora 0.15.0 — primeira etapa de desempenho

Base: main 0.14.0; confirmar versão instalada e versionCode antes de publicar.

- ZIP: navegação em diretórios explícitos e implícitos, 100 itens por página, sem extrair o arquivo inteiro.
- Prévia de texto UTF-8 limitada a 128 KiB; imagem raster estática reduzida a até ~1024 px, arquivo interno até 8 MiB. GIF apenas primeiro quadro.
- Um índice de metadados em memória, limitado a 25 mil entradas e 50 mil nós, identificado por caminho, tamanho e data de alteração. Sem manter ZipFile aberto.
- Leitura de ZIP em executor separado de mutações; alterações de arquivos continuam serializadas.
- Movimentação no mesmo FileStore tenta Files.move sem substituição; caso contrário, preserva cópia com SHA-256.
- Não inclui edição interna, extração seletiva, ZIP protegido, RAR/7Z nem player de mídia dentro do ZIP.

## Testes manuais
1. Abrir ZIP de 1 GB com centenas de imagens, verificar tempo da primeira listagem e ausência de extração integral.
2. Navegar para subpasta, retornar, avançar páginas (mais de 500 entradas), abrir texto e PNG/JPEG; fechar durante carregamento e verificar que o modal não reaparece.
3. Testar arquivos vazios, ZIP corrompido e nomes perigosos; nenhuma alteração no original.
4. Mover um arquivo grande entre pastas no armazenamento interno, verificar origem, destino e duração. Testar cartão SD e conflito de nomes; manter integridade.
5. Durante transferência grande, abrir ZIP independente. Verificar navegação e conclusão sem perda de dados.
6. Medir RAM, latência, tamanho de APK e comparar com base no mesmo aparelho. Não presumir ganhos antes de medir.
7. Compilar e testar APK assinado com a mesma chave antes de distribuir.
