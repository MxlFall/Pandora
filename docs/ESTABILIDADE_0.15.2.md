# Pandora 0.15.2
- Operações pesadas: até três, com executor separado e bloqueio conservador de caminhos canônicos sobrepostos; sem fila ilimitada. Não é serviço persistente. Destinos compartilhados são bloqueados por segurança.
- Lixeira: navegação e leitura de descendentes; restaurar/excluir apenas itens completos na raiz.
- Áudio: capa incorporada, título/artista/álbum, fila Media3, shuffle, repetição, busca temporal e foco de áudio. Reprodução ainda vinculada à atividade.
- CBR: Junrar 8.1.2 (https://github.com/junrar/junrar/releases/tag/v8.1.2), leitura de páginas em memória com limites, sem extrair para disco; sem senha ou volumes. Licença em licenses/junrar-LICENSE.txt.
- SD: permissões existentes não garantem escrita em cartão removível no Android 10. A integração completa SAF ainda é necessária; não prometer acesso gravável.
- Referência de arquitetura do player: https://developer.android.com/media/media3/exoplayer/playlists e https://developer.android.com/media/media3/session/background-playback (serviço futuro).
- Testes JVM de conflitos de caminhos e roteamento CBR; validação física pendente.
