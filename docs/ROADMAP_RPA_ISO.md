# Pandora — suporte futuro a RPA e ISO

Solicitação do usuário em 2026-12-28. Confirmar se também deseja integração no Forja; este documento é para Pandora. Não interromper a Etapa 1 da Galeria.

## RPA
Referência: https://www.decompiler.com/rpa (usa unrpa; navegação, extração e previews). Implementar leitor offline RPA 2.0/3.0 inicialmente, com detecção de versão, índice interpretado de forma restrita sem executar pickle arbitrário, limites de descompressão, validação de offsets e caminhos, navegação e extração individual/múltipla/completa. RPYC é compilado; descompilação é recurso separado, não promessa desta etapa.

## ISO
Referências de experiência: EX File Manager 1.6.0 e RS File Manager 2.3.2, XAPK fornecidos pelo usuário. Comparar comportamento real quando disponíveis no ambiente. Implementar ISO 9660, extensões Joliet/Rock Ridge e avaliar UDF conforme amostras; testar ISO de PSP. Leitura aleatória sem extrair disco inteiro, previews por stream ou cache temporário limitado. Não assumir que toda imagem de disco usa ISO 9660.

## Arquivos internos
PNG/JPG e formatos já suportados: visualizadores existentes. PMF: avaliar demux/decodificação de vídeo PSP. AT3: avaliar ATRAC3/ATRAC3plus conforme cabeçalho. SFO: metadados PARAM.SFO. PRX/ELF: metadados e hexadecimal, sem executar. BIN: identificar por assinatura quando possível, fallback hexadecimal. TXT/INI/XML: leitor de texto. Preservar arquivos originais e permitir extração mesmo sem preview. Verificar licenças dos decodificadores e não prometer compatibilidade universal.

## Aceite
Navegação offline, arquivos grandes, extração segura contra travessia de caminhos, arquivos malformados, limites de memória e espaço, cancelamento, limpeza de temporários, testes Android e regressões. Nenhum código implementado por este documento. Agendar após a etapa atual, sem gerar APK isolado para este planejamento.


## Implementação inicial — branch pandora/ui-consistency-pass
- Leitor Java isolado RPA 2/3 (pickle restrito a dados, sem executar Python), ISO 9660/Joliet, navegação paginada de 200 itens, leitura de fragmentos e extração por arquivo, pasta ou contêiner inteiro, sem sobrescrever.
- Catálogo compartilhado e interface Android: RPA/ISO como arquivo navegável; PRX/PMF/AT3/BIN/ELF com assinatura e hexadecimal; SFO com campos de metadados quando válidos; imagens comuns e mídia compatível com WebView até 8 MiB; texto até 64 KiB. Arquivos grandes continuam extraíveis, sem promessa de reprodução direta.
- Limitações: não implementados Rock Ridge, UDF, ISO multi-extent, variantes RPA não padrão, reprodução PMF/ATRAC, descompilação RPYC, múltipla seleção de entradas ou cancelamento acionável pela interface. A extração tem limite total de 6 GiB. A leitura do índice é reexecutada a cada navegação; avaliar cache seguro em amostras grandes.
- Teste Java isolado: `python tools/test-pandora-containers.py` (RPA2, RPA3 protocolos 2/4, ISO sintético, travessia de caminho, pickle global e offset inválido). JS validado com `node --check`. Não equivale a testes de Android: validar compilação Gradle, interfaces em aparelho, amostras reais PSP/Ren'Py e regressão da galeria antes de gerar APK.
- Referências RS/EX XAPK fornecidos: inspecionados nomes de pacotes e estrutura dos arquivos; comparação interativa ainda pendente, sem reutilização de código proprietário.
