# EX File Manager — Menu contextual de seleção

Fonte: captura de tela fornecida pelo usuário em 26/11/2026. Referência de comportamento visual, não de código proprietário.

## Evidência na captura

- Seleção ativada por toque longo; no exemplo o cabeçalho muda para **X 2/4** (2 itens selecionados de 4 visíveis).
- No canto direito do cabeçalho aparecem duas ações de seleção representadas por ícones. Suas funções exatas **não foram testadas**; selecionar tudo/inverter seleção é uma hipótese a confirmar.
- Os itens mostram indicadores de seleção (círculos vazios nos não selecionados e marcação nos selecionados).
- Uma barra fixa **inferior** aparece apenas durante a seleção, com cinco ações e seus respectivos ícones/rótulos: **Copiar, Cortar, Apagar, Renomear, Mais**.
- **Mais** abre menu vertical contextual com ícones e as ações visíveis:
  - Esconder
  - Compartilhar via na... (texto truncado na captura)
  - Compartilhar
  - Adicionar à reprodu... (texto truncado)
  - Reproduzir
  - Desencriptar
  - Encriptar
  - Compactar
  - Topo
  - Pesquisar na Web
  - Propriedades
  - Mover para
  - Copiar para
- O caminho atual permanece visível abaixo do cabeçalho. O vídeo/captura **não demonstra** o resultado de cada item do menu.
- Um banner de anúncio aparece no original; o Pandora não terá anúncios na área de gerenciamento.

## Direção funcional para o Pandora

1. Toque curto abre o item, sem indicadores de seleção.
2. Toque longo inicia seleção, selecionando o item pressionado.
3. Cabeçalho contextual compacto com fechar, contagem selecionados/total e ações de selecionar tudo/inverter.
4. Barra inferior **exclusiva** do modo seleção: Copiar, Cortar, Apagar, Renomear, Mais.
5. Ações que possam alterar ou remover arquivos devem validar quantidades, permissões e possíveis colisões antes de executar.
6. **Apagar não deve excluir definitivamente** antes de existir lixeira restaurável; deixar indisponível ou mostrar explicação clara.
7. Os itens adicionais de Mais serão expostos **à medida que estiverem implementados**. Evitar menus que fingem funcionar.
8. Priorizar Propriedades, Compartilhar e Copiar para/Mover para; depois Compactar, Esconder, reprodução, criptografia e integrações web.

## Estado

Somente referência visual/documentação até que código, compilação e testes indiquem implementação.
