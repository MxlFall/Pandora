# Padrão visual Pandora
- A tela inicial usa a grade original de cinco colunas da v0.15.3, com a posição dos cartões e atalhos preservada. Removida a segunda Biblioteca; Compactados, Vídeo e Aplicativos com nome atualizado.
- Ícones e letras pequenos/médios, ações equivalentes reutilizam ICONS/actionIcons e os vetores nativos existentes. Sem textos descritivos nos atalhos da home.
- Módulos têm listas compactas, grade opcional, filtros com ícones, busca, ordenação e preferências persistentes. Biblioteca usa estante por padrão.
- Ícones reais de aplicativos instalados e APKs: carregamento lazy pelo WebView, PNG pequeno e cache limitado. Outros pacotes mantêm ícone de categoria.
- Preservar cores sépia e tokens de tema claro/escuro. Não redesenhar a tela inicial sem solicitação.
- Reconhecimento de extensão não implica decodificador nativo. Formatos sem suporte específico permanecem reconhecidos, com abertura externa quando disponível.

- Leitores nativos de documentos/áudio reutilizam os recursos mv_* nos controles e menus; miniaturas PDF, CBZ e APK também no explorador e lixeira. A compatibilidade de codecs depende do Android e do leitor correspondente.
