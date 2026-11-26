# Testes manuais de cópia e movimentação — Pandora

**Somente com arquivos de teste. Não utilizar documentos pessoais importantes nesta fase.**

## Preparação
1. Conceda acesso pelo seletor do Android a uma pasta de testes.
2. Crie `Origem` e `Destino`.
3. Coloque em `Origem` três arquivos pequenos descartáveis (TXT, JPG, MP3, por exemplo).

## Verificações
- [ ] Selecione dois arquivos pelas caixas de seleção. O contador deve mostrar `2/3`.
- [ ] Selecione **Copiar**, entre na pasta `Destino` e selecione **Colar**.
- [ ] Confirme que as cópias abrem e os originais permanecem em `Origem`.
- [ ] Tente copiar os mesmos arquivos novamente para `Destino`. O Pandora deve informar que os nomes já existem, sem sobrescrever.
- [ ] Selecione um terceiro arquivo, pressione **Recortar**, navegue ao destino e confirme **Mover**.
- [ ] Confirme que o arquivo chegou íntegro ao destino e foi removido da origem.
- [ ] Copie uma pasta inteira de testes e confira a estrutura das subpastas.
- [ ] Tente copiar uma pasta para dentro dela mesma; a operação deve ser recusada.
- [ ] Tente **Recortar** uma pasta: deve ser recusado nesta fase, por segurança.
- [ ] Selecione **Cancelar** no modo de destino e confirme que nenhuma alteração é feita.
- [ ] Verifique que **Renomear** e **Propriedades** continuam funcionando.

## Restrições
- A transferência não sobrescreve arquivos existentes.
- Arquivos copiados são reabertos e comparados por SHA-256 antes de concluir a operação.
- Movimentação de pastas está desabilitada até testes adicionais.
- Se a cópia der certo, mas apagar a origem falhar, os dois arquivos poderão permanecer; isso deve ser informado.
- Enquanto a operação executa, pode haver espera sem barra de progresso detalhada. Uma interface de progresso e cancelamento é uma melhoria futura.
- Nesta versão ainda não há lixeira nem exclusão definitiva.
- As operações dependem das permissões concedidas ao provedor de documentos do Android.
