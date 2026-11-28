# Pandora 0.17.3 — Archive Compatibility
Base assinada 0.17.2, run 46118219061, versionCode 44, mesma assinatura.
- ZIP criptografado: Zip4j 2.11.5, leitura de nomes, senha via opção na aba, validação de uma entrada criptografada, abertura/extração com CRC/autenticação do motor. Senha não enviada a tarefas persistentes. Edição e criação de ZIP com senha não incluídas. Cache privado de materialização, limpeza no encerramento normal da ponte; encerramento abrupto pode deixar temporários.
- RAR: motor Junrar já presente, leitura de RAR clássico (não promete RAR5, senha ou volumes). Navegação, abertura seletiva, cópia/extração e verificação pelo motor.
- TAR, TAR.GZ, TGZ e GZ: Commons Compress 1.27.1 e GZIPInputStream. Leitura e extração; TAR é sequencial e pode ser mais lento. Links e entradas especiais rejeitados. GZ sem índice possui tamanho inicialmente desconhecido. TAR sem checksum de conteúdo não oferece a mesma garantia que ZIP.
- Limites: 25 mil entradas, 2 GiB por entrada, 6 GiB de expansão, 512 MiB para visualizador, 1 GiB de cache. Novos formatos somente leitura. Para extração, abrir o compactado e selecionar itens. Edição SAF e 7Z pendentes.
- Testes unitários: AES ZIP com senha incorreta/correta, TAR/GZ, extração seletiva. Testes reais necessários: RAR4/RAR5, imagens, APK, TAR.GZ grande, arquivo malicioso, memória, senha, cartão SD e regressão dos leitores.
