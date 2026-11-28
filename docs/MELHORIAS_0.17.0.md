# Pandora 0.17.0 — Archive Editor
Base assinada 0.16.9, run 46114038140, versionCode 41, mesma configuração de assinatura.

- ZIP local: renomear arquivo/pasta, apagar seleção, criar pasta, copiar arquivos/pastas reais e colar no ZIP. Operações em tarefa com reserva exclusiva do ZIP; origem de inclusão somente leitura.
- Reconstrução por streaming para arquivo temporário na mesma pasta. Validação de caminhos, colisões, quantidade, CRC e tamanho. Commit exclusivamente por troca atômica, sem fallback destrutivo; falha/cancelamento conserva original. Arquivos preservados podem ser recomprimidos, portanto tempo depende do tamanho. Mantém nome, conteúdo, data e comentário quando disponíveis; não promete preservar todos os campos extras/metadados ZIP.
- Cartão SD via SAF não permite substituição segura nesta etapa; edição bloqueada com mensagem. Cortar/colar entre ZIPs, senhas e novos formatos ainda pendentes.
- Marcador pequeno de tipo nas miniaturas do explorador, ZIP, galeria, capas de documentos e vídeos do módulo. Mantém símbolo de play dos vídeos. Tooltip contém extensão; ícones são por categoria.
- Testar: renomear pasta implícita com subpastas, apagar múltiplos itens, adicionar arquivos/pastas, criar vazia, conflitos, cancelamento, falta de espaço, integridade e ausência de alteração quando falha; miniaturas em grade/lista/compacto e seleção.
