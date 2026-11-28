# Pandora 0.17.6 — Advanced Compression
Base assinada 0.17.5 (46121686239), versionCode 47, mesma assinatura.
- Criação de ZIP, 7Z, TAR e TAR.GZ com escritor streaming limitado a 25 mil entradas, 2 GiB por arquivo e 6 GiB expandidos. Níveis guardar/rápido/standard/melhor; TAR sem compressão, 7Z LZMA2 com dicionário até 8 MiB ou COPY.
- ZIP com senha AES-256 via Zip4j, confirmação e comentário opcional. Nomes de entradas continuam visíveis. Senha não incluída no snapshot das tarefas; array de execução zerado ao finalizar. Não salva senha em preferências.
- Compactação individual preserva nome e conteúdo na raiz, também para novos formatos. SAF usa staging e cópia verificada. Não sobrescreve destinos. Valida ZIP por SHA-256 dos dados da origem; demais formatos releem entradas e verificam tamanho/contagem e integridade do motor quando disponível. TAR não possui CRC por arquivo.
- Senha em 7Z, RAR de criação e volumes divididos não oferecidos. ZIP protegido vazio não é criado. Validação adicional pode aumentar duração da criação. Testes unitários round trip, senha, comentário e colisão. Testes práticos no aparelho pendentes.
