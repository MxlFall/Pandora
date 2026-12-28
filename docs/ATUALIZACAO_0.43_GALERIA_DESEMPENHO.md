# Pandora 0.43 — Galeria e desempenho
Data: 28/12/2026. Branch: `correcoes/pandora-0.43`.

## Escopo
- Revisão interna combinada da Galeria e do desempenho; nenhum redesign de telas, temas, navegação ou ferramentas.
- Referências comportamentais: RS File Manager 2.3.2 e Galeria Pro 6.28.1, fornecidos como XAPK. Os arquivos de referência não foram copiados, modificados ou distribuídos no aplicativo. Não houve benchmark comparativo dos aplicativos de referência.
- Processamento local, sem serviço de conversão ou miniatura online.

## Implementação
- Miniaturas: cache persistente único para WebView e visualizações nativas, leitura do disco antes da fila de decodificação, compartilhamento dos resultados de MediaStore e limites de espaço mantidos. Índice LRU incremental, sem enumeração e ordenação do diretório a cada 32 gravações ou a cada ultrapassagem do antigo limite fixo de 1.800.
- Galeria: validação da identidade/revisão do arquivo; não consulta novamente os itens já validados pelo índice durante a etapa de busca complementar. Preserva uma listagem anterior durante revalidação e evita publicação/recálculo quando os mesmos arquivos permanecem (inclusive se foram enumerados em ordem diferente). Limita a retenção de miniaturas distantes já renderizadas; a janela pré-carrega as próximas sem alterar a grade existente.
- Explorador: mantém os dados, a ordenação e as imagens existentes quando a revalidação periódica confirma uma listagem idêntica. Revalidação menos frequente durante a navegação; operações locais ainda invalidam as pastas afetadas.
- Movimentação: caminho de renomeação sem recursão somente quando a montagem emulada do Android é comprovadamente a mesma, com isolamento por dispositivo e usuário. Em sistemas desconhecidos, permanece a validação recursiva sem links simbólicos. Transferências entre volumes e SAF conservam cópia temporária, SHA-256, verificação da origem e remoção após confirmação.
- Renomeação: caminho direto de uma operação para renomear um único item sem conflito; trocas, ciclos e nomes que exigem etapa temporária conservam o rollback anterior.
- Compactados: buffers reaproveitados por operação; modos rápido/normal de ZIP evitam recomprimir extensões de mídia/pacotes tipicamente já comprimidos, preservando o nível máximo explícito. Verificação do conteúdo, CRC, limites de expansão, colisões e cancelamento preservados.

## Validação prevista
- Regressões JavaScript com 4.000 registros e alterações de revisão/tamanho.
- Testes JVM: 4.096 miniaturas, reabertura do cache, poda LRU, preservação de arquivo alheio ao cache, pasta de profundidade superior à validação recursiva no caminho de montagem comprovada, ZIP de 1.024 arquivos com criação e extração verificada.
- Testes Android API 29 e 35: índice de 1.280 imagens reais sintéticas, deduplicação, decodificação, gravação/reabertura do cache; movimentação/renomeação de árvore de 3.072 arquivos com verificação do conteúdo e identidade de inode quando a montagem é comprovada. As demais suítes existentes continuam em execução.
- Nenhum APK de lançamento gerado neste estágio.

## Limites
Os tempos dependem do aparelho, armazenamento, formato, permissões, volume e tamanho dos dados. A movimentação imediata por alteração de metadados não se aplica à cópia entre volumes ou a provedores SAF que exijam copiar. Os testes de emulador não garantem desempenho equivalente ao RS File Manager em um aparelho físico; a comparação de desempenho deve ocorrer no dispositivo alvo antes de concluir a versão de lançamento.

## Resultados confirmados
Código validado: `5f211f3c46958c68c57b693fb63e99fca2f41bdc`.
- Pandora Reconstruction Checks — execução 52409948961: sucesso (regressões JS, verificação de contêineres, compilação Kotlin e testes JVM).
- Pandora Library, Music and Archive Runtime — execução 52409948967: sucesso em Android 10/API 29 (25 testes, 58,527 s da suíte de instrumentação) e Android 15/API 35 (25 testes, 37,993 s da suíte de instrumentação).
- Os tempos registram a suíte completa, não medições isoladas de uma operação nem comparação com o RS File Manager.

Etapa interna aprovada nos testes automatizados. Próxima atualização: organização da interface, conforme a decisão do usuário, e validação prática no aparelho físico antes de distribuir a versão final.
