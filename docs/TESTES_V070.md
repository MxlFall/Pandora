# Pandora v0.7.0 — Roteiro de validação da versão assinada

**Usar apenas arquivos de teste e fazer cópia de segurança antes de testar operações destrutivas.**

## Instalação
- [ ] Instalar o APK `Pandora-signed-release` sobre a versão v0.6.0 assinada, sem desinstalar o aplicativo.
- [ ] Confirmar que o Android manteve os dados do aplicativo e concedeu acesso ao armazenamento conforme antes.
- [ ] Confirmar que a Home abre diretamente Interno e SD, sem tela intermediária.

## Janelas e navegação
- [ ] Abrir `Download`, pressionar `+` na barra superior e navegar com a nova janela para outra pasta.
- [ ] Alternar entre as janelas e verificar que cada uma lembra sua pasta.
- [ ] Testar deslizar horizontalmente entre janelas quando houver mais de uma.
- [ ] Fechar uma janela e confirmar que a outra permanece.
- [ ] Abrir armazenamento interno e SD em novas janelas pelo menu.
- [ ] Na raiz do armazenamento, Voltar deve retornar à Home.

## Organização
- [ ] Confirmar grade média por padrão, com pastas sem miniaturas de fotos e sem contornos.
- [ ] Testar Lista, Compacto, Grade; Maior, Médio e Menor.
- [ ] Ordenar Nome/Tipo/Tamanho/Data com Crescente e Decrescente.
- [ ] Testar aplicação a todas as pastas, preferências locais e arquivos ocultos.
- [ ] Confirmar que `Atualizar` foi removido do menu; operações devem atualizar listagens.

## Seleção e ações
- [ ] Toque longo inicia seleção, com marcas pequenas ao lado das miniaturas e não sobre elas.
- [ ] Um único botão no cabeçalho alterna Selecionar todos / Desmarcar todos.
- [ ] O menu `⋮` permanece no cabeçalho em modo seleção.
- [ ] Barra inferior: Copiar, Cortar, Apagar, Renomear e Mais.
- [ ] Depois de Copiar ou Cortar, a barra inferior muda para Colar, Novo, Cancelar.
- [ ] Avisos aparecem centralizados e desaparecem automaticamente após cerca de 2,4 s.

## Arquivos e segurança
- [ ] Criar pasta e arquivo, renomear sem substituir nomes existentes.
- [ ] Selecionar 2 arquivos e abrir Propriedades: mostrar o tamanho somado e quantidade de arquivos.
- [ ] Selecionar uma pasta com subpastas e abrir Propriedades: contar arquivos e subpastas recursivamente.
- [ ] Renomeação em lote: nome + número e prefixo + nome original, preservando extensões.
- [ ] Compartilhar arquivos usando o sistema Android.
- [ ] Copiar e mover arquivos e pastas entre diretórios de teste, sem sobrescrever nomes.
- [ ] Apagar deve solicitar confirmação de envio para Lixeira, sem exclusão definitiva.
- [ ] Na Home, abrir Lixeira, restaurar e conferir caminho original.
- [ ] Confirmar que excluir definitivamente na Lixeira exige confirmação.
- [ ] Compactar aparece nas opções como `em desenvolvimento`, sem executar alteração nos arquivos.

## Limitações
- Não remover o Pandora com arquivos na Lixeira: a desinstalação remove dados internos do aplicativo.
- O acesso total ao armazenamento compartilhado continua sujeito às restrições do Android em diretórios privados de outros apps.
- A cópia entre volumes pode ser lenta; arquivos são verificados antes da remoção da origem.
- O gerenciamento de janelas conserva a pasta atual por janela durante a sessão do Explorador.
- Compactação, criptografia, reprodução e serviços externos ainda exigem implementação posterior.

## Erros a registrar
Capture tela ou vídeo curto do resultado. Informe o nome da ação e se ficou verde ou vermelho no GitHub Actions.
