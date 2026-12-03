# Pandora 0.27 — Vistoria e estabilização
Base: 0.26 assinada (47062024635). versionCode 67. Sem incorporação das propostas futuras.
## Revisão estática e correções
- Gerenciador/SD/lixeira: conferir metadados da árvore da origem antes de removê-la após cópia; não apagar se alterada; cópia local sincroniza o temporário e usa nome temporário curto. Guardas não substituem transações do filesystem; limite de 100000 itens e profundidade 48 para conferência. Cancelamento durante conferência pode manter duas cópias.
- Tarefas: devolver falha ao usuário e liberar registro se ocorrer OutOfMemoryError; atualizar índices após mutações mesmo quando houve falha parcial. Permissões e limite de três operações permanecem.
- Compactados: cancelar observadores obsoletos e limitar atualização ao tab correto; verificar revisão novamente dentro da trava de leitura; preservar cache protegido e senhas durante o processo para não invalidar consumidores ativos ao destruir WebView. Cache protegido de sessões anteriores continua sujeito à limpeza existente na materialização posterior; não afirmar exclusão imediata ao fechar janela.
- Galeria/visualizador: descartar pré-carregamento não aplicável.
- Conversor: limitar nomes de saída UTF-8 sem quebrar caracteres.
- Biblioteca/PDF, música e vídeo: revisão de pontos de ciclo de vida, edição de PDF e reprodução em segundo plano; nenhuma mudança funcional específica nesses motores nesta versão. Interface sem redesign global; revisar visualmente em aparelho.
- CI: registrar certificados e metadados do APK para auditoria, sem mudar chave ou applicationId. Novos testes JVM de cópia com nomes longos, alteração de origem e raiz de caminhos. Sem testes físicos ou medições; não é homologação completa.
## Vistoria prática antes de 0.28
Testar no Android 10/Moto E7 e aparelho principal: criação/renomeação durante cópia, conflitos, SD, baixa memória, restauração/subpastas, áudio e vídeo em background/notificação, gestos/zoom, PDF extração/corte com cópia e original, CBR/CBZ/DOCX/EPUB, galeria 70/170 itens, ZIP/RAR/7Z internos, conversões lote/PDF, tema e voltar de visualizadores. Usar dados descartáveis nas operações destrutivas. Não iniciar novas funções sem validação e autorização.
