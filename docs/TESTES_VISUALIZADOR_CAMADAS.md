# Pandora — Visualizador de camadas e fluxo de edição

## Escopo
- Visualizador de PSD/PSB e IPV com painel lateral recolhível: miniaturas reais, seleção, visibilidade, isolamento e restauração.
- Leitura sem alterar o documento. O padrão preserva a composição final gravada quando disponível; as alternâncias recompõem as camadas raster.
- PSD/PSB: RGB e cinza de 8 bits, canais RAW, PackBits, ZIP e ZIP com predição quando suportados pelo WebView. Nomes Unicode, posição, opacidade, grupos e modos de mesclagem básicos.
- IPV: variante de registros com snapshots raster RPNG. Reconstrução de RPNG a partir de runs transparentes e atlas PNG, incluindo coordenadas de origem inferior e transparência. Prévia final identificada por registro, não por busca arbitrária de PNG.
- Editor: visão inicial ampla, ferramentas em faixa inferior, controles sob demanda, cancelamento por ferramenta com restauração do histórico e aplicação; proporções horizontal/vertical alternáveis.

## Validação
- Testes automatizados sintéticos PSD/IPV: dimensões, canais, transparência, truncamento, runs RPNG, visibilidade, restauração e interação com o editor.
- Teste JVM de prévia IPV: ignora imagem histórica, lê o registro final e rejeita tamanho de registro corrompido.
- Testes executados sem gerar APK.

## Limites
- 64 MiB, 16 MP, 200 camadas; orçamento adicional de decodificação para evitar pressão de memória. Prévia de composição até 1500 px por lado; a fonte permanece intacta.
- PSD com máscaras, efeitos, objetos inteligentes, recortes de camada, grupos complexos ou outros modos de cor pode ter diferença na recomposição; a prévia mesclada é preservada quando disponível.
- IPV: compatibilidade limitada à variante RPNG suportada. Os nomes são numerados; propriedades e ordem avançadas ainda precisam de amostras com camadas ocultas/reordenadas, grupos e mesclagem. Se a composição divergir, o painel avisa e mantém a prévia original na restauração.
- Visual e interação inspirados pela referência sem copiar a interface ou seus recursos proprietários. Teste em dispositivo Android ainda necessário.
