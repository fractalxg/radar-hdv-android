# Radar HDV

Leitor flutuante de regiões da tela para Android. Cada identificação tem nome, tipo, posição e tamanho. O app usa MediaProjection e ML Kit no próprio aparelho. A versão 1.1 substitui a detecção automática do mercado pelo editor manual. O catálogo anterior continua acessível.

## Teste de calibração

1. Toque em **Ativar Radar** e autorize sobreposição e captura da tela inteira. Não mostre dados privados durante a captura.
2. Volte ao jogo ou à tela de teste e abra **Áreas → Criar área**. Informe um nome único, por exemplo Preço. Escolha **Texto OCR**, **Imagem** ou **Lista de elementos**.
3. Toque em **Desenhar na tela** e arraste na diagonal. Arraste o centro para mover e os cantos para redimensionar. O cabeçalho do painel também pode ser arrastado. Durante o desenho, os toques ficam no editor até conferir ou cancelar.
4. Toque em **Conferir**. Veja o recorte e, para texto, a transcrição. Use as setas para mover um pixel e os controles de largura e altura para refinar. Se a janela cobrir o alvo, toque em **Conferir sem painel** para uma prévia fixa. Volte ao vivo para retomar as leituras.
5. Para escolher o retorno, toque em uma palavra reconhecida ou arraste na horizontal pelo trecho. Para rolar, deslize na vertical pelo espaço entre as linhas ou pela margem direita. A borda verde mostra a seleção na tela. A laranja delimita a área de origem. Ajuste pelos cantos ou pelo centro e toque em **Conferir**. O app guarda a posição para ler o conteúdo que aparecer ali, mesmo que o valor mude.
6. Dê um nome próprio à subárea, como Preço ou Quantidade. Use **Voltar e manter subárea** para selecionar outro trecho no mesmo nível. **Criar subárea** também permite desenhar manualmente campos de texto ou imagem dentro de qualquer área. Mover e redimensionar a região externa reposiciona seus campos internos.
7. Toque em **Salvar tudo** em qualquer nível. Em **Leitura**, cada definição aparece com um único nome e retorna somente os campos internos finais. Sem subáreas, toda a região é lida. Em **Calibrar**, edite ou remova campos individuais e salve novamente.
8. Encerre e reabra o painel. Verifique se a definição retorna com todos os campos na orientação original. Salve antes de girar o aparelho.

As imagens e o texto bruto ficam na memória. As definições, regex e correções aplicadas são salvas no aparelho. O painel recolhido suspende o processamento e mantém a autorização de captura até o encerramento. O intervalo é ajustável em Configurações.

## Janela e bordas

Na aba **⚙**, ajuste largura, altura e transparência em tempo real. As preferências ficam salvas. Use **Mostrar todas** ou marque os nomes individualmente para ver as bordas das áreas salvas na orientação atual. Ocultar a borda mantém a leitura ativa.

Em **Leitura**, o botão **Conferir sem painel** no topo captura uma prévia de todos os campos sem a janela nem as bordas. Toque em **Prévia fixa · Voltar ao vivo** para retomar.

## Regex e treino

1. Em **Áreas**, escolha **Texto OCR** na área ou subárea. Abra **Regex**, escolha uma regra salva ou preencha nome e código. Exemplo de nome **Preço** com código `Preço:\s*([0-9.]+)`.
2. Digite `Preço: 12.500 kamas` ou use o texto da prévia. **Testar regex** deve mostrar `12.500`. Toque em **Salvar e usar regex**, depois **Salvar tudo**. A biblioteca usa RE2, sem lookaround nem referências retroativas. Retorna o primeiro grupo da primeira ocorrência ou a ocorrência inteira quando não há grupos.
3. Em **Treinar**, a captura fica fixa sem o painel. Os campos finais mostram o OCR, a extração e o valor previsto para o banco. Imagens aparecem como recortes. É possível digitar um exemplo na entrada do OCR.
4. Substitua o valor final por `12500` e toque em **Aplicar correções**. Repita o teste com a mesma entrada. **Leitura** também aplica a correção. Altere o texto para `Preço: 12.900 kamas` e confira que o novo preço permanece intacto.
5. Para desfazer, reproduza a entrada e toque em **Esquecer correção**. O app guarda o valor corrigido associado ao campo, à regex e ao hash do texto original. Apenas Registrar grava o item no histórico.

## Localizar uma área móvel

1. Crie a área **Item** com o formato e o tamanho desejados. Inclua detalhes visuais estáveis, como o ícone ou a moldura. Salve as subáreas.
2. Em **Treinar**, toque em **Memorizar** se o Item estiver na posição original. Se já mudou de lugar, use **Ajustar na tela**, arraste o centro até o alvo e confirme em **Memorizar**. Os cantos também permitem redimensionar.
3. Desloque o Item mantendo o tamanho. A busca compara amostras de cor com a tela atual. Quando há uma localização única, a borda acompanha o alvo e o painel mostra X e Y em pixels a partir do canto superior esquerdo.
4. A posição em **Treinar** muda ao vivo. Use **Nova captura de teste** para renovar os valores congelados. Em **Leitura**, os recortes internos acompanham a posição detectada automaticamente. Se a posição não for confirmada, a leitura desse conjunto é suspensa.
5. Afaste o painel para não cobrir o alvo. Mudanças de escala ou de aparência podem exigir nova calibração. Evite áreas uniformes e imagens repetidas. **Desativar busca** remove a referência e volta ao recorte fixo.

A referência visual é uma amostra de até 320 pixels da área escolhida. Fica no armazenamento privado do app e é removida ao desativar a busca ou excluir a área.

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
- As bordas e os nomes de áreas com listas ficam fixos por padrão. Para voltar a seguir uma janela móvel, abra Treinar e toque em **Bordas fixas · permitir busca móvel**.
- Abra Treinar para revisar a coleta. Ela fica na memória da sobreposição. Ao trocar de item, toque em **Novo item** com o próximo item na tela. Encerrar o serviço descarta os trechos. As definições e correções aplicadas ficam salvas.
- Em Regex, **Sem filtro** desvincula apenas o campo atual. **Excluir** pede confirmação e apaga a regra e suas correções de todas as áreas.

## Histórico de itens

- **Lista** reconhece as duas colunas numéricas e também as linhas de características. As antigas áreas de preços passam a usar Lista. A coleta tolera espaços diferentes em intervalos como `4a 5` e `4 a 5`. Toque no contador para abrir a coleta em um painel rolável de altura fixa.
- Em **Treinar**, confira os campos, marque **Permitir registro** na área desejada e toque em **Registrar**. A autorização fica salva por área. Troque de item usando **Novo item** em Leitura para começar outra coleta.
- O histórico SQLite no aparelho guarda os textos finais com data e hora. Para listas de elementos, o primeiro recorte da lista também fica salvo como miniatura. A comparação usa os campos da mesma definição, ignora maiúsculas e ordem das linhas de listas e preserva a quantidade de ofertas iguais. Valores ou quantidades diferentes geram novos registros.
- Abra **Histórico** no app ou **Treinar → Consultar registros** na sobreposição para pesquisar por nome, característica ou preço. A consulta inclui áreas apagadas e mostra cinco resultados por página.

## Área inativa e troca de item

- Leitura mostra **Área inativa** e suspende a coleta da definição se algum campo OCR ficar vazio, a regex não retornar valor ou o painel cobrir o recorte. A coleta anterior fica oculta enquanto a leitura estiver incompleta.
- Use uma subárea de texto simples chamada **Nome** dentro de Item. Duas leituras completas com um nome novo reiniciam as listas dessa definição. Para outra oferta com o mesmo nome ou definições sem Nome, toque em **Novo item**.
- Role em qualquer direção mantendo linhas em comum. Treinar reaproveita a lista quando a página visível pertence à coleta e a identidade confere. Confira os valores antes de registrar.

## Lista de elementos

1. Em **Áreas → Criar área**, nomeie a definição como quiser. Para associar uma lista ao nome do produto, desenhe o painel inteiro, crie a subárea de texto **Nome** e outra subárea para a lista. Também é possível usar a lista diretamente como área principal.
2. Escolha **Lista de elementos**, orientação e número de posições visíveis (1 a 24). Desenhe a faixa inteira. Alinhe as divisórias a elementos de tamanho uniforme, incluindo espaços vazios e a distância entre itens.
3. Use **Campo do primeiro elemento** para desenhar cada imagem ou texto dentro da primeira posição. Os campos podem se sobrepor. Em texto, configure a regex e, se necessário, um valor padrão para OCR vazio. Um campo com texto que falha na regex exige revisão.
4. Volte mantendo o campo, escolha o identificador e salve tudo. A lista é lida novamente a cada captura. Posições sem texto e sem contraste visual suficiente são ignoradas. Um identificador repetido ou valor ausente aparece como `?` para correção em **Treinar**.
5. Em **Treinar**, toque no nome da área para abrir ou recolher os campos. Confira os resultados antes de registrar. O código de imagem é uma assinatura visual aproximada do recorte. Mudanças de escala, fundo e texto sobreposto podem alterá-lo. A associação automática a nomes de recursos fica para uma etapa futura.

### Exemplo vertical de ofertas

Crie **Recurso → Ofertas**, vertical com quatro posições. Inclua as quatro linhas, sem cabeçalho nem preço médio. Desenhe **Quantidade** no número sobre o ícone, **Gemas** e **Kamas** nas colunas correspondentes. Selecione Quantidade como identificador, use padrão `1` e confira a prévia quando o número estiver pouco legível. Cada linha associa os valores à sua quantidade mesmo que a ordem mude.

### Exemplo horizontal de receita

Crie **Receitas → Ingredientes**, horizontal com oito posições. Inclua toda a faixa de ícones. Desenhe **Ícone** evitando o texto sobreposto e escolha-o como identificador. Desenhe **Quantidade** sobre a fração e use a regex `/\s*([0-9]+)` para extrair 22 de 5/22.

As áreas antigas com leitura de lotes ou ingredientes continuam funcionando. Para experimentar a lista configurável sem alterar o modelo anterior, crie uma nova definição.

## Atalhos para usar na loja

- Use **Ativar Radar** para iniciar a captura. Em **Leitura**, selecione uma área na faixa de nomes para executar o OCR apenas nela ou volte a **Todas**. O atalho **Treinar** dessa área abre os campos correspondentes.
- Em **Treinar**, os nomes ficam no topo. Abrir outro grupo recolhe o anterior e mantém as edições na captura atual.
- Abra **Histórico** sem iniciar a captura. Pesquise por nome, preço ou área. Use **Atualizar** após um novo registro. O **Catálogo** anterior continua disponível separadamente.
