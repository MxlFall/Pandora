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

## Validação confirmada — 18/12/2026

- HEAD `e0bb9ade`: [compilação Kotlin, testes JVM e regressões JS aprovados](https://github.com/MxlFall/Pandora/actions/runs/50408032301).
- [Smoke com entrada Android nativa aprovado nas APIs 29 e 35](https://github.com/MxlFall/Pandora/actions/runs/50408032247), incluindo toque prolongado em pasta/arquivo, marcação e desmarcação por arraste, rolagem normal, identidade da miniatura, miniaturas sob demanda, intervalo de 141 arquivos, renomeação com SHA-256 preservado, ZIP, Galeria, Biblioteca, seleção de álbuns e Favoritos. A revisão `579158cc` anterior ao índice ainda teve falha em um job; o resultado aprovado citado é o da revisão posterior completa. Não são medições de desempenho no Moto E7.

## Continuidade — transferência local e reconhecimento de formatos

- Movimentação direta de pasta no mesmo FileStore, sem recópia do conteúdo, somente após a validação limitada da árvore existente (sem links simbólicos/itens especiais). Sem usar REPLACE_EXISTING ou ATOMIC_MOVE (este último pode substituir um destino). Se a movimentação direta for indisponível e origem/destino permanecerem em estado apropriado, usa o fluxo anterior de cópia temporária, SHA-256 e conferência da origem antes de remoção. Nenhuma alteração no motor SAF ou na regra de segurança para copiar entre volumes. Uma aplicação externa pode alterar arquivos fora do controle dos locks do Pandora; não prometer atomicidade da validação diante dessas alterações.
- Buffer de 64 KiB alocado uma vez sob demanda por transferência, reutilizado na cópia e na leitura de verificação de diversos arquivos. Sem diminuir a proteção SHA-256 ou o flush/sync. Uma consulta de atributos fornece tamanho e data; recusa arquivo não regular. Locks distinguem leitura e escrita também ao entrar diretamente no motor local. Links simbólicos quebrados no destino passam a contar como colisões.
- Reconhecimento por extensão preserva a precedência de sufixos compostos e arquivos ocultos, sem listas intermediárias/split por nome. Testes de equivalência, Unicode e pontos repetidos adicionados.
- Testes JVM: identidade do arquivo no movimento direto, fallback forçado de cópia verificada, preservação de conteúdo em diferentes tamanhos, recusa de links no interior da árvore, destino com link quebrado. Smoke real: cópia e transferência de pasta descartável via ponte compartilhada, SHA-256 antes e depois e preservação da origem da cópia. Novos resultados ainda pendentes de CI. Sem alterar versão, assinatura ou publicar APK.

## Continuidade — metadados de áudio e encerramento da indexação

- Evita consultas de gêneros quando não há faixas no MediaStore ou os gêneros de todas as faixas já foram encontrados; pula categorias vazias, tenta a chave de caminho direto antes de canonicalizar cada membro. Preserva primeiro gênero não vazio por faixa e não altera tipos/ordem de módulos. O fallback por sistema de arquivos continua ativo.
- Interrupção do executor durante fechamento/destruição do aplicativo não é mais absorvida como erro opcional de MediaStore. Verificação também por item em diretórios grandes; queries que já estão bloqueadas no provedor ainda podem demorar para retornar. Não adiciona botão de cancelar varredura.
- Testes de exceção opcional, interrupção anterior e durante query; testes Android ainda pendentes. Sem APK de distribuição.
