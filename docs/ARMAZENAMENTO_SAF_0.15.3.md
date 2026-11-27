# Pandora 0.15.3 — cartão SD
- Android 10: escrita em volume removível usa Storage Access Framework. Android 11+: escrita direta onde disponível, SAF quando necessário ou já autorizado.
- Permissões de árvore persistidas no sistema; apenas provedor de armazenamento externo, volume correspondente e pasta autorizada. Não amplia acesso a outras pastas.
- Solicitação ao faltar acesso, ou menu da pasta > Autorizar escrita no cartão SD. Operação não é repetida automaticamente.
- Criar, renomear, copiar, mover, enviar à lixeira, restaurar e compactar/extrair ZIP: ponte SAF. Leitura atual continua pelo File (arquivos legíveis). Não é suporte a todos os provedores de documentos nem a áreas privadas Android/data e obb.
- Transferências para SAF verificam SHA-256 por arquivo antes de finalizar. Cópia temporária com nome exclusivo; sem sobrescrever. Se exclusão falhar, mantém cópia.
- ZIP usa cache interno temporário antes de publicar no cartão; exige espaço interno. RAR permanece visualização, não extração geral.
- Permissões inválidas/revogadas exigem nova autorização. Android 11+ pode restringir seleção da raiz do cartão.
- Testes de escopo e volume adicionados. Teste em aparelho físico pendente.
