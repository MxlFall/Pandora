# Pandora 0.43 — Aplicativos e instalação de pacotes

## Alterações
- Menu local dos arquivos APK, XAPK e APKS: instalar, examinar conteúdo, extrair ou consultar informações. Mesmo fluxo para pacotes aninhados em compactados; extração mantém o original e usa Documents/Pandora/Compactados. Ícones reais quando disponíveis, inclusive backups APKS, e filtros por formato no módulo Aplicativos.
- Pré-inspeção por manifesto Android binário de cada APK, não pelo nome externo ou por metadados JSON não confiáveis. Exibe identificador, versão, API mínima/alvo, tamanho, módulos internos, arquiteturas e instalação existente; permissões e certificados quando o Android consegue ler um APK independente.
- Seleção do APK base pelo manifesto, verificação de identidade e versão de todos os módulos, duplicidade de base/split, dependências declaradas, ABI, API mínima, limites de entradas, tamanho e CRC do conteúdo dos pacotes. Seleção limitada a conjuntos de uma única variante; variantes múltiplas não são instaladas indiscriminadamente.
- Preparação pelo PackageInstaller nativo também para APK único, com confirmação do Android, reporte de resultado do sistema, cancelamento antes de confirmar e abandono de sessão em falha. A solicitação de instalação não é apresentada como instalação concluída.
- XAPK com OBB: dados reconhecidos e extraíveis; instalação automática dos OBB não foi implementada. Instalar somente os APKs exige escolha explícita e pode resultar em aplicativo incompleto. Não tenta contornar as restrições de Android/obb.
- Mantém backup de apps instalados sem dados pessoais, navegação geral de compactados e extração parcial. Tudo local; nenhum pacote de referência é publicado. Limites: 128 APKs/2 GiB, 4 MiB por manifesto, e os limites existentes de cache/extração de compactados.

## Referências e testes
Inspeção estática privada dos seis XAPK fornecidos: manifestos e módulos reais, incluindo RS File Manager 2.3.2 com base, config ARM64 e dois módulos megaNativeSo. RS declara Android API 32; não foi instalado nem executado. O código novo é independente.
Regressão JS executada localmente. CI deve compilar, executar testes JVM de seleção e rejeição de conjuntos, e testes instrumentados nas APIs 29/35 com APK próprio assinado e conjunto sintético assinado por ferramentas Android, incluindo preparação de sessão real e abandono sem instalar. A confirmação final do usuário e a instalação no aparelho físico continuam dependentes de teste manual; sem APK assinado intermediário.
