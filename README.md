# Radar HDV

Assistente Android para acompanhar anúncios e preços no mercado de Dofus Touch. A leitura usa MediaProjection e ML Kit no aparelho. Room guarda itens, miniaturas, características e preços. O app não controla os toques do jogo.

## Primeira sessão

1. Toque em **Iniciar assistente** e autorize a janela flutuante e a captura de tela. Evite mostrar dados privados durante a captura.
2. Abra um item no mercado. Arraste o cabeçalho do painel para reposicionar ou toque em − para recolher.
3. Use **Encerrar sessão** na tela inicial para interromper a captura e a janela. Em **Catálogo**, busque um item para consultar lotes, características e anúncios.
4. Em **Configurações**, ajuste o intervalo de leitura ou calibre as regiões do OCR. Durante a calibração o registro fica suspenso. A precisão depende da resolução, do idioma e da escala do jogo.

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

Instale a primeira versão assinada e salve itens. Publique uma versão superior com a mesma chave. Confira o aviso, o botão na tela inicial e a verificação em **Configurações → Atualizações**. Teste também com notificações desativadas. Interrompa o download e negue a permissão de instalação para conferir as novas tentativas. Autorize a instalação e confirme no Android. Verifique a nova versão, a remoção do aviso e a preservação do catálogo.
