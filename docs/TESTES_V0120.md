# Pandora v0.12.0 — revisão de preferências, arquivos ocultos e vídeo

**Prioridade:** validar em um aparelho real Android 10+ e instalar **por cima** da versão anterior, sem desinstalar. Usar arquivos descartáveis para operações de escrita.

## 1. Preferências persistentes
- Abrir Explorador > menu ⋮ > Visual > **Mostrar Arquivos Ocultos**.
- Ajustar grade, tamanho, ordem e direção. Fechar o Pandora completamente e reabrir: as opções devem permanecer.
- Testar **Aplicar a todas as pastas** ligado e desligado. Com desligado, a preferência é individual por pasta.
- Abrir Galeria, ajustar grade e opções, fechar e reabrir o aplicativo: os ajustes da Galeria também devem permanecer.
- Não é necessário resetar as preferências antigas do dispositivo; armazenamento WebView local continua no mesmo pacote.

## 2. Ocultos e toque longo
- Em pastas com itens `.nomedia`, `.Pandora`, `.oculto`, verificar ícone, miniatura e nome com **opacidade reduzida**, sem desaparecer.
- Desligar “Mostrar Arquivos Ocultos”: os itens devem sumir; religar: reaparecer.
- Manter o dedo sobre um arquivo por cerca de 0,44 s; deve entrar no modo de seleção, **sem menu branco de Copiar/Selecionar tudo**.
- Mover levemente o dedo durante o toque (até ~14 px) para conferir que a seleção não é cancelada por qualquer tremor.
- Pesquisar e renomear: texto continua editável/selecionável nos campos de formulário.

## 3. Home e visualizador
- Verificar versão exata **v0.12.0** em letras pequenas no canto superior esquerdo da Home.
- Verificar novo fundo **cinza neutro** ao abrir PNG transparente e SVG predominantemente preto; barras e menus devem continuar marrom/bege.
- Testar toque para controles, zoom, duplo toque, rotação e deslizar lateral entre fotos sem zoom.

## 4. Vídeos — primeiro visualizador interno
- Abrir MP4 H.264/AAC ou WebM comum pelo Explorador: tela interna com controles nativos da WebView.
- Pausar, retomar, buscar na linha do tempo, mudar para anterior/próximo dentro da pasta.
- Android Voltar fecha o vídeo e retorna ao mesmo diretório.
- Testar MKV/AVI/WMV incomum: **não há garantia de codec nativo**. Se não tocar, deve haver mensagem e “Abrir com” para app externo.
- Na prévia Hatchable, mídias fictícias não devem fingir playback real.

## 5. RPG Maker MV/MZ
- Uma imagem `.rpgmvp` que já contém PNG válido deve abrir diretamente sem chave.
- Um recurso criptografado de **projeto próprio/autorizado** continua solicitando chave válida quando não foi informada.
- Após informar uma chave válida uma vez, testar outras imagens do mesmo projeto na pasta `img`: a chave deve ser reutilizada durante a sessão.
- A chave não é persistida em disco; após reiniciar o app, o recurso protegido pode voltar a solicitá-la.
- O arquivo original nunca deve ser alterado.

## 6. Regressão
- Confirmar a Galeria rápida e com miniaturas visíveis.
- Criar um ZIP e extrair um pequeno grupo de arquivos descartáveis; originais preservados.
- Verificar acesso ao armazenamento interno e SD, Lixeira, copiar/mover/renomear.

## Implementado neste corte vs. pendências
**Implementado no código desta versão:** persistência de preferências, opacidade de ocultos, toque longo mais tolerante, fundo cinza para imagens, badge real da versão, player HTML5 local e abertura RPG Maker sem repetição desnecessária de chave na mesma sessão.

**Ainda não implementado como recurso final:** leitura IPV do ibisPaint, ZIP como nova aba e extração parcial selecionada, progresso real/cancelamento/retomada em segundo plano para todas as transferências, Media3/LibVLC e decodificadores TIFF/RAW/JXL. Esses recursos exigem validações técnicas e testes próprios; não confundir com as extensões já reconhecidas pelo catálogo.
