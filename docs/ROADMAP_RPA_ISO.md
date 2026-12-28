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
