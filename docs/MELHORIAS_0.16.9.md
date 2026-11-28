# Pandora 0.16.9 — multitarefa e compactação em lote
Base assinada 0.16.8, run 46110987712, versionCode 40, mesma configuração de assinatura.

- Separação de locks de leitura e escrita: miniaturas e visualizador podem ler o mesmo ZIP; movimentações independentes não bloqueiam leitura. Conflitos reais com escrita continuam protegidos. Cópia e compactação reservam origem em leitura, destino em escrita; extração seletiva reserva nomes específicos do destino. Executor de miniaturas independente.
- Retorno dos visualizadores internos sem limpeza de cache ou reconstrução do explorador quando nada mudou; atualização preservada quando necessário. Fundo de janela escuro para reduzir flashes. Requer teste em dispositivo.
- Compactar individualmente: duas ou mais pastas, cada uma com seu nome completo + .zip, conteúdo na raiz (sem pasta redundante), inclusive ZIP vazio; mesmo destino e nível. Não substitui ZIP existente; erros por pasta; cancelamento mantém concluídos; SAF preservado.

Testar: abrir e deslizar em ZIP enquanto miniaturas e transferência de pasta irmã estão ativas; mover o próprio ZIP deve continuar protegido. Retornar de imagem, vídeo e documento, medir tempo e verificar scroll. Selecionar três pastas, incluindo vazia e com subpastas; conferir raiz, nomes, CRC, colisão e cancelamento, no armazenamento interno e SD. Verificar compactação tradicional. Sem medição de desempenho em aparelho nesta entrega.
