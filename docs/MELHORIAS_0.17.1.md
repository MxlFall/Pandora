# Pandora 0.17.1 — Archive Transfer & Integrity
Base assinada 0.17.0, run 46116674844, versionCode 42; mantém aplicação e assinatura.
- Copiar/cortar entre diretórios do mesmo ZIP com uma única reconstrução transacional. Não extrai itens em pasta temporária; mantém pasta de origem implícita se ficar vazia.
- Copiar entre ZIPs distintos: extração somente da seleção em cache privado, CRC e adição transacional ao destino. Origem intacta; não implementa mover entre ZIPs ou para fora do ZIP.
- Verificar integridade: valida caminhos, árvore, tamanho e CRC de todas as entradas, com progresso/cancelamento e sem extração. Limites atuais 25 mil entradas, 2 GiB por entrada e 6 GiB descomprimidos; senha ainda não suportada.
- Clipboard com revisão (tamanho e data) do ZIP, rejeição de conflitos e pasta descendente, atualização das abas e cache de miniaturas por revisão.
- Testes de movimentação, cópia, colisão, CRC corrompido. Testar em aparelho: copiar para subpasta, cortar de subpasta para raiz, copiar entre dois ZIPs, cancelar, arquivo corrompido, SD leitura. Escrita via SAF continua bloqueada; sem novos formatos nesta etapa.
