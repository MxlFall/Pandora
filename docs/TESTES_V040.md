# Plano de teste — Pandora 0.4.0

Esta versão é experimental. **Use arquivos descartáveis** até a estabilidade estar confirmada.

## Instalação
1. Instalar a atualização debug por cima da versão debug anterior, se o Android aceitar.
2. Se aparecer `Assinaturas incompatíveis`, não é falha da nova interface: a chave debug de outra execução pode ser diferente.
3. Depois que a assinatura **release** permanente estiver ativada, usar somente APKs de `Pandora Signed Release` para futuras atualizações.

## Permissão global
- Na primeira abertura, deve aparecer a apresentação do Pandora e o pedido de acesso global.
- Android 10: solicita permissões de armazenamento legadas.
- Android 11+: leva à opção `Permitir gerenciamento de todos os arquivos` nas Configurações.
- Ao voltar, a página inicial deve carregar sem pedir uma pasta específica.
- A permissão não remove as restrições do Android a pastas privadas de outros apps.

## Tela inicial
- [ ] Título PANDORA e paleta escura marrom/bege.
- [ ] Armazenamento interno e Cartão SD no topo.
- [ ] Atalhos compactos em cinco colunas.
- [ ] Barra inferior com Lixeira, Backup, Config. e Utilidades.
- [ ] Módulos ainda não implementados informam claramente `Em desenvolvimento`.

## Explorador
- [ ] Entrar no armazenamento interno e encontrar `DCIM`, `Download`, `Music` etc.
- [ ] A visualização inicial é **grade média de quatro colunas**.
- [ ] Pastas e arquivos não apresentam checkbox na navegação comum.
- [ ] Imagens mostram miniaturas locais; vídeos quando possível; APKs com ícones dos aplicativos; capa de áudio quando embutida.
- [ ] Pastas com imagens mostram prévia quando disponível.
- [ ] Toque comum abre pasta/arquivo.
- [ ] Toque longo entra em modo de seleção.
- [ ] A opção Selecionar também existe no menu `⋮`.
- [ ] Ao sair da seleção, todas as caixas de marcação desaparecem.
- [ ] Menu `⋮` permite alternar entre lista e grade.
- [ ] Copiar e colar não substitui arquivos existentes.
- [ ] Mover apenas arquivos individuais até testes de integridade adicionais.
- [ ] Criar pasta e renomear funciona na pasta selecionada.

## Limitações esperadas
- Módulos de galeria, biblioteca, música e conversão ainda são planejados.
- Algumas miniaturas dependem dos codecs suportados pelo próprio Android.
- O cartão SD pode ter restrições extras impostas pelo fabricante.
- A primeira versão assinada com chave de release diferente das chaves debug poderá exigir uma única reinstalação.

## Relatar um erro
Informe o modelo do aparelho e a versão Android, a operação feita, o resultado esperado e o ocorrido. Um vídeo curto ou captura de tela facilita a correção.
