# Radar HDV

Leitor flutuante de regiões da tela para Android. A moldura principal agrupa campos de texto e imagem. O app usa MediaProjection e ML Kit no próprio aparelho. A versão 1.1 substitui a detecção automática do mercado pelo editor manual. O catálogo anterior continua acessível.

## Desenho ao vivo

1. Em **Áreas → Criar área**, desenhe a moldura principal incluindo detalhes estáveis. Dê um nome no painel junto ao recorte. Arraste qualquer canto para ajustar a moldura e a borda superior para mover o conjunto. Toque no espaço livre dentro da moldura para selecioná-la novamente. A moldura com campos serve apenas para localização e agrupamento. Arraste o painel pelo cabeçalho se ele cobrir alguma informação.
2. Desenhe os campos dentro da moldura sem sair do editor. Nomeie cada um e escolha **Texto** ou **Imagem**. Em **Texto**, escolha **Texto simples** ou **Lista**. A prévia é atualizada durante o desenho. Toque em um campo para editá-lo, arraste o centro para mover ou o canto inferior direito para redimensionar.
3. Arraste um círculo verde de um campo até outro para criar uma ligação. Repita o gesto para desfazer só essa ligação. Texto, imagem e lista podem ter vários vizinhos dentro da mesma moldura. Os nomes ligados aparecem na prévia e no registro. Para repetir um recorte, selecione **Copiar campo**. A cópia mantém tamanho, tipo, filtro e configurações, com nome próprio e sem ligações.

   Quando as duas listas ficam lado a lado, a primeira ligação compatível de cada lista também combina as linhas. O Radar associa valores alinhados pela altura. O OCR lê cada coluna separadamente. Uma linha sem par é omitida, salvo quando há um valor padrão na coluna vazia.

   Para Trigo, desenhe **Lotes** sobre os ícones e **Preços** sobre a última coluna. Em **Lotes**, informe `1` em **Valor se faltar nesta coluna ligada**. Assim, o preço `11` sem número no ícone retorna `1 | 11`. Confira a prévia, pois um número perdido pelo OCR também pode acionar o valor padrão.

4. Toque em **Salvar**. O Radar memoriza a moldura sem o painel e abre **Leitura** automaticamente. Listas ligadas com valor padrão mostram somente as ofertas visíveis, sem juntar preços de recursos diferentes.
5. Para configurar regex, listas de elementos ou campos aninhados adicionais, mantenha **Editar** pressionado em **Áreas**. Use **Usar campo** para voltar ao nível anterior. Em modelos simples, **Voltar ao desenho** reabre a edição visual. Modelos complexos abrem diretamente no editor avançado.

**Exemplo:** em uma área chamada Item, desenhe uma lista para Gemas e outra para Kamas. Uma linha com 614 e 70.000 retorna `614 | 70.000`. As demais ligações associam campos inteiros. Para associar ícones e mais de duas colunas, use **Tipo → Lista de elementos** no formulário.

O registro no histórico é opcional. Recolher a janela pausa o processamento.

## Campos sobrepostos

Selecione o campo e toque em **Ocultar**. Desenhe sobre ele sem mover o recorte anterior. Em **Campos ocultos**, toque em **Mostrar** no campo desejado para trazê-lo para frente, ou em **Mostrar todos**. Ocultar afeta apenas o desenho e os toques durante essa edição. A prévia, o reconhecimento, as ligações e os registros continuam usando todos os campos. Ao reabrir o editor, todos ficam visíveis.

## Janela e bordas

Na aba **⚙**, ajuste largura, altura e transparência em tempo real. As preferências ficam salvas. Use **Mostrar todas** ou marque os nomes individualmente para ver as bordas das áreas salvas na orientação atual. Ocultar a borda mantém a leitura ativa.

Em **Leitura**, abra **Ordem dos campos** e use ↑ ou ↓. As mudanças são salvas na hora. Em **Editar campos**, use o mesmo controle e toque em **Salvar** para voltar à leitura. Duas colunas ligadas mudam de posição juntas.

## Ícones com quantidades

1. Desenhe um campo envolvendo a faixa de ícones inteira, inclusive os lugares vazios. Deixe de fora o título e o texto abaixo da faixa.
2. Escolha **Texto → Lista** e arraste de um círculo ao outro da própria faixa. Repita para voltar à lista simples. Ajuste a direção e o total de posições iguais. Para a receita da chave, use **Horizontal**, **8 posições** e **Após /**.
3. A prévia mostra cada ícone junto ao valor. O Radar amplia o topo de cada posição e faz duas leituras, uma com contraste aumentado. Em `19/1`, a quantidade necessária é 1. Quando as leituras válidas discordam ou falta a barra nas duas, confira o `?` em **Resultado**. Use **Texto inteiro** para rótulos livres.
4. O registro inclui uma assinatura visual aproximada por posição e a miniatura da primeira faixa. A assinatura não identifica o nome do recurso. Um ícone sem contraste e sem rótulo legível pode passar despercebido.

## Regex e treino

1. Em **Áreas**, escolha **Texto OCR** na área ou subárea. Abra **Regex**, escolha uma regra salva ou preencha nome e código. Exemplo de nome **Preço** com código `Preço:\s*([0-9.]+)`.
2. Digite `Preço: 12.500 kamas` ou use o texto da prévia. **Testar regex** deve mostrar `12.500`. Toque em **Salvar e usar regex**, depois **Salvar e conferir**. A biblioteca usa RE2, sem lookaround nem referências retroativas. Retorna o primeiro grupo da primeira ocorrência ou a ocorrência inteira quando não há grupos.
3. Em **Resultado**, a captura fica fixa sem o painel. Os campos finais mostram o OCR, a extração e o valor previsto para o banco. Imagens aparecem como recortes. É possível digitar um exemplo na entrada do OCR.
4. Substitua o valor final por `12500` e toque em **Aplicar correções**. Repita o teste com a mesma entrada. **Leitura** também aplica a correção. Altere o texto para `Preço: 12.900 kamas` e confira que o novo preço permanece intacto.
5. Para desfazer, reproduza a entrada e toque em **Esquecer correção**. O app guarda o valor corrigido associado ao campo, à regex e ao hash do texto original. Apenas Registrar grava o item no histórico.

## Localização e desempenho

Salvar memoriza amostras visuais da moldura e das regiões fora dos campos variáveis. Em áreas sem campos, as amostras incluem o conteúdo. Para atualizar áreas antigas, deixe o alvo visível e use **Resultado → Ajustar moldura**. Se não houver contraste suficiente, o app avisa e usa posição fixa.

Ao mover a janela mantenha a escala e a orientação. **Leitura** verifica a última posição antes de procurar em toda a tela. A busca completa também roda periodicamente para conferir ambiguidades. Se o alvo memorizado sumir, a leitura fica suspensa. Mantenha o painel afastado da moldura. **Resultado** usa uma captura fixa. Volte a **Leitura** para acompanhar alterações. Abra **Resultado** para revisar e registrar os valores atuais.

O Radar compara os pixels dos recortes antes de repetir o OCR. O intervalo conta a partir do início da leitura anterior, sem processar dois quadros ao mesmo tempo. Veja em **⚙** o tempo do último ciclo ao vivo e a quantidade de campos processados ou reaproveitados. O tempo total inclui a aquisição do quadro, a localização e o processamento dos campos.

Referências técnicas: [Google ML Kit, resolução e desempenho](https://developers.google.com/ml-kit/vision/text-recognition/v2/android) e [OpenCV, comparação de modelos com máscara](https://docs.opencv.org/4.x/de/da9/tutorial_template_matching.html). A busca de amostras é implementada em Kotlin.

## Desenvolvimento

Kotlin, Jetpack Compose e Material 3 nas telas. O serviço do WindowManager mantém uma janela Android Views para o painel e a calibração. O painel de início usa duas colunas quando há largura suficiente. A base de captura, OCR e armazenamento vem do RPGOverlay. A atualização segue a [referência do Caderno](https://github.com/fractalxg/caderno-android/tree/v1.15.1).

Use JDK 25, SDK 37.0 e Build Tools 37.0.0. Mínimo Android 8.0. Execute `./gradlew :app:testDebugUnitTest :app:assembleDebug`. No Windows, use `.\\gradlew.bat :app:assembleDebug`. O APK de desenvolvimento fica em `app/build/outputs/apk/debug/`. Instale uma versão de produção para receber atualizações de produção.

## Produção

O identificador permanente é `io.github.fractalxg.radarhdv`. O banco é separado do app anterior. Mudanças no esquema exigem migração Room.

Crie uma única chave PKCS12 fora do projeto. Guarde uma cópia segura e a senha separadamente. Use a mesma senha para a chave e o arquivo.

```sh
keytool -genkeypair -alias radar-hdv -keystore ~/radar-hdv.p12 -storetype PKCS12 -keyalg RSA -keysize 4096 -validity 12000
keytool -list -v -keystore ~/radar-hdv.p12 -alias radar-hdv
```

Em Settings → Secrets and variables → Actions, configure os secrets ANDROID_KEYSTORE_B64 (conteúdo do arquivo em Base64) e ANDROID_STORE_PASSWORD. Defina as variáveis ANDROID_KEY_ALIAS (radar-hdv) e ANDROID_CERT_SHA256 (impressão SHA-256 do certificado). Nunca envie a chave ao Git. Com GitHub CLI autenticado, os secrets podem ser cadastrados sem gravar valores no histórico.

```sh
base64 < ~/radar-hdv.p12 | tr -d '\\n' | gh secret set ANDROID_KEYSTORE_B64
gh secret set ANDROID_STORE_PASSWORD
gh variable set ANDROID_KEY_ALIAS --body radar-hdv
```

Após configurar o certificado e validar o commit, publique uma tag superior à última versão estável.

```sh
git tag -a v1.0.0 -m "Versão 1.0.0"
git push origin v1.0.0
```

O workflow android-release valida a tag e calcula versionCode como 1 + major × 1000000 + minor × 1000 + patch. Minor e patch vão até 999 e o limite total é 2100000000. O job testa, compila, alinha, assina e compara o SHA-256 antes de publicar radar-hdv-1.0.0.apk.

## Teste de atualização

Instale a primeira versão assinada e salve itens. Publique uma versão superior com a mesma chave. Confira o aviso, o botão na tela inicial e a verificação em **Ajustes → Atualizações**. Teste também com notificações desativadas. Interrompa o download e negue a permissão de instalação para conferir as novas tentativas. Autorize a instalação e confirme no Android. Verifique a nova versão, a remoção do aviso e a preservação do catálogo.

## Listas roláveis e filtros

- Em Áreas, edite Características como Texto OCR → Lista. Desenhe a janela inteira de efeitos. Para preços, use também Texto OCR → Lista e enquadre as duas colunas numéricas com a divisória no centro, sem ícones, cabeçalho ou preço médio. Cada par sai como `649 | 74,000`. Linhas sem os dois valores reconhecidos são ignoradas.
- Em Leitura, comece no topo e aguarde duas leituras iguais. Role para baixo mantendo duas ou três linhas em comum. A coleta inclui as linhas novas automaticamente e preserva ofertas repetidas. Sem linhas em comum, volte um pouco ou use **+ Manual**. Se todas as linhas forem idênticas, o OCR não distingue rolagem de repetição.
- Abra Resultado para revisar a coleta. Ela fica na memória da sobreposição. Ao trocar de item, toque em **Novo item** com o próximo item na tela. Encerrar o serviço descarta os trechos. As definições e correções aplicadas ficam salvas.
- Em Regex, **Sem filtro** desvincula apenas o campo atual. **Excluir** pede confirmação e apaga a regra e suas correções de todas as áreas.

## Histórico de itens

- **Lista** reconhece as duas colunas numéricas e também as linhas de características. As antigas áreas de preços passam a usar Lista. A coleta tolera espaços diferentes em intervalos como `4a 5` e `4 a 5`. Toque no contador para abrir a coleta em um painel rolável de altura fixa.
- Em **Resultado**, confira os campos, marque **Permitir registro** na área desejada e toque em **Registrar**. A autorização fica salva por área. Troque de item usando **Novo item** em Leitura para começar outra coleta.
- O histórico SQLite no aparelho guarda os textos finais com data e hora. Para listas de elementos, o primeiro recorte da lista também fica salvo como miniatura. A comparação usa os campos da mesma definição, ignora maiúsculas e ordem das linhas de listas e preserva a quantidade de ofertas iguais. Valores ou quantidades diferentes geram novos registros.
- Abra **Histórico** no app ou **Resultado → Consultar registros** na sobreposição para pesquisar por nome, característica ou preço. A consulta inclui áreas apagadas e mostra cinco resultados por página.

## Área inativa e troca de item

- Em **Leitura → Fora de vista**, deixe marcados apenas os campos que precisam aparecer. Por padrão todos são obrigatórios. Uma lista ligada por altura conta como um resultado. A escolha fica salva por área no aparelho.
- Um texto vazio, uma regex sem resultado ou uma imagem sem contraste oculta apenas o campo opcional. Um campo obrigatório sem leitura suspende a área e aparece pelo nome no aviso. Sem campos marcados, qualquer resultado válido basta. Quando o nome do item está ausente, a coleta de novas páginas fica suspensa para não misturar itens.
- A localização da moldura continua independente dessa escolha. Se ela não for encontrada com segurança, o Radar indica **Moldura não localizada**.
- Use uma subárea de texto simples chamada **Nome** dentro de Item. Duas leituras completas com um nome novo reiniciam as listas dessa definição. Para outra oferta com o mesmo nome ou definições sem Nome, toque em **Novo item**.
- Role em qualquer direção mantendo linhas em comum. Resultado reaproveita a lista quando a página visível pertence à coleta e a identidade confere. Confira os valores antes de registrar.

## Lista de elementos

1. Em **Áreas → Criar área**, nomeie a definição como quiser. Para associar uma lista ao nome do produto, desenhe o painel inteiro, crie a subárea de texto **Nome** e outra subárea para a lista. Também é possível usar a lista diretamente como área principal.
2. Escolha **Lista de elementos**, orientação e número de posições visíveis (1 a 24). Desenhe a faixa inteira. Alinhe as divisórias a elementos de tamanho uniforme, incluindo espaços vazios e a distância entre itens.
3. Use **Campo do primeiro elemento** para desenhar cada imagem ou texto dentro da primeira posição. Os campos podem se sobrepor. Em texto, configure a regex e, se necessário, um valor padrão para OCR vazio. Um campo com texto que falha na regex exige revisão.
4. Toque em **Usar campo**, escolha o identificador e salve a área. A lista é lida novamente a cada captura. Posições sem texto e sem contraste visual suficiente são ignoradas. Um identificador repetido ou valor ausente aparece como `?` para correção em **Resultado**.
5. Em **Resultado**, use Trocar área para selecionar os campos. Confira os resultados antes de registrar. O código de imagem é uma assinatura visual aproximada do recorte. Mudanças de escala, fundo e texto sobreposto podem alterá-lo. A associação automática a nomes de recursos fica para uma etapa futura.

### Exemplo vertical de ofertas

Crie **Recurso → Ofertas**, vertical com quatro posições. Inclua as quatro linhas, sem cabeçalho nem preço médio. Desenhe **Quantidade** no número sobre o ícone, **Gemas** e **Kamas** nas colunas correspondentes. Selecione Quantidade como identificador, use padrão `1` e confira a prévia quando o número estiver pouco legível. Cada linha associa os valores à sua quantidade mesmo que a ordem mude.

### Exemplo horizontal de receita

Crie **Receitas → Ingredientes**, horizontal com oito posições. Inclua toda a faixa de ícones. Desenhe **Ícone** evitando o texto sobreposto e escolha-o como identificador. Desenhe **Quantidade** sobre a fração e use a regex `/\s*([0-9]+)` para extrair 22 de 5/22.

As áreas antigas com leitura de lotes ou ingredientes continuam funcionando. Para experimentar a lista configurável sem alterar o modelo anterior, crie uma nova definição.

## Atalhos para usar na loja

- Use **Ativar Radar** para iniciar a captura. Em **Leitura**, selecione uma área na faixa de nomes para executar o OCR apenas nela ou volte a **Todas**. A aba **Resultado** permite revisar a área selecionada.
- Abra **Histórico** sem iniciar a captura. Pesquise por nome, preço ou área. Use **Atualizar** após um novo registro. O **Catálogo** anterior continua disponível separadamente.
