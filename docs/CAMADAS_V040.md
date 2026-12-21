# Visualizador de camadas PSD/IPV — v0.40

## Escopo implementado

O painel compartilhado em `PandoraMediaActivity` continua não destrutivo e usa os decodificadores limitados `PandoraPsdLayers` e `PandoraIpvLayers`. A composição pode ser seletiva por camada, com grupos quando existirem nos dados PSD, miniaturas sob demanda, isolamento, restauração da visibilidade original e exportação PNG em faixas limitadas.

A prévia agora usa `MediaZoomView`, permite zoom/deslocamento e oferece um fundo quadriculado opcional. O painel informa o arquivo e distingue composição reconstruída validada contra a prévia incorporada. Em IPV, onde o perfil reconhecido não contém nome ou modo de mesclagem, a interface mostra somente `ID` e `Não informado`; não inventa metadados.

## Limites e fallbacks

- PSD/PSB: somente estrutura raster reconhecida, RGB/cinza de 8 bits, canais e modos suportados. Grupos, máscaras e recursos fora do perfil reconhecido são recusados com a prévia achatada disponível.
- IPV: somente o perfil de descritores e PNG reconhecido. Projetos sem composição válida ou com recursos desconhecidos não são apresentados como editáveis.
- Não há gravação nativa de PSD/IPV nem promessa de edição de camadas. A exportação gera uma imagem PNG separada e nunca sobrescreve o original.
- Limites de camadas, pixels, memória descomprimida, tempo e cache permanecem nos decodificadores; tarefas são canceladas ao sair.

## Validação

- `PandoraPsdLayersTest` e `PandoraIpvLayersTest` cobrem leitura, ordem, opacidade, máscaras, bandas, miniaturas, integridade e fallbacks.
- A interface nova exige confirmação visual em telefone pequeno/grande e arquivos reais com grupos, máscaras, transparência e muitas camadas; essas validações físicas permanecem pendentes.
- Nenhum APK intermediário, mudança de versão ou alteração de assinatura foi feito neste bloco.
- Validação final no commit `197842e`: checks/JVM, debug, [seleção](https://github.com/MxlFall/Pandora/actions/runs/50868678829) e [abertura externa](https://github.com/MxlFall/Pandora/actions/runs/50868678823) passaram.
