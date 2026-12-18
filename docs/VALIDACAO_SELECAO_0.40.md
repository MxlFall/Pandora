# Continuidade da validação de seleção · 18/12/2026

Base: `441692573aa690c96530d12d927baeabb3faf69c`, branch `reconstrucao/pandora-0.39`. O trabalho anterior foi preservado.

- [CI de compilação, testes JVM e regressão JS](https://github.com/MxlFall/Pandora/actions/runs/50351907425): aprovado.
- [Smoke Android](https://github.com/MxlFall/Pandora/actions/runs/50351907623): API 29 aprovada em todos os cenários (explorador, arquivo/pasta, arraste marcado/desmarcado, rolagem, miniaturas sob demanda, intervalo de 141 itens, renomeação real com SHA-256 preservado, ZIP, Galeria, Biblioteca, álbuns e Favoritos). Tempos do emulador não são medidas do Moto E7.
- API 35: toque prolongado e alternância de seleção por toque passaram; falha no primeiro arraste. No trace DOM, o primeiro movimento chegou 409 ms após touchstart (14545 → 14954), enquanto o controlador ativa a seleção após 420 ms. O movimento antecipado cancelou a marcação, e o gesto horizontal mudou para Início. O comando adb draganddrop usa o timeout de toque longo do sistema, que pode variar. O trace não sustenta atribuir esta falha a uma regressão do produto.
- O smoke agora injeta uma sequência nativa DOWN, pausa explícita de 750 ms, MOVE (trajeto de 550 ms), UP, mantendo downTime comum, pelo UiAutomation de uma instrumentação descartável, com ponto inicial e final medidos. Sem mudar as asserções de seleção, o limite de 420 ms do produto ou a rolagem normal. O fixture não é distribuído e não integra o APK Pandora.
- Verificação local de sintaxe JS/Bash/XML; compilação do fixture e teste Android pendentes do novo workflow. Não considerar o Android 15 aprovado até terminar o novo smoke.
- Sem alteração de versão, assinatura, main ou release. A versão 0.40 (86) segue reservada para o término da validação.

## Continuidade — índice de módulos e Galeria

- Classificação de formatos antes de consultar caminhos canônicos e construir JSON de arquivos sem módulo. Preservadas as categorias sobrepostas, ordem, limites, exclusão do diretório de saída apenas do Conversor, checagem de leitura, links simbólicos, deduplicação e validação de caminho. A mesma consulta de atributos fornece tamanho e data para itens, miniaturas e identidade de leitura; esta identidade usa o mesmo algoritmo e valores anteriores, sem migrar histórico.
- Galeria: no fallback por arquivos, decide se o formato é imagem/vídeo antes de consultar legibilidade e atributos de arquivo; reutiliza o snapshot de atributos para miniatura e item.
- Cobertura JVM acrescentada para formatos com mais de um módulo, extensões de arquivo desconhecidas, conversor e identidade persistente de leitura. Smoke passa a ser disparado também após mudanças no índice e nos arquivos da interface de seleção, além das mudanças no roteiro/fixture. Compilação, testes e ganho real ainda pendentes; não declarar melhoria de tempo medida. Sem APK, versão ou assinatura novos.
