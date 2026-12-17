# PRIME TV + — Guia de Geração e Distribuição Gratuita de APK

Este pacote contém o código-fonte completo do aplicativo Android **PRIME TV +** pronto para gerar arquivos `.apk` instaláveis fora da Google Play Store (celulares, tablets e Android TV), sem dependência da loja ou serviços pagos.

---

## 1. Identificador e Atualizações Futuras
- **Application ID (pacote):** `com.aistudio.primetvplus.rmvqzn`
- **Versão atual (`app/build.gradle.kts`):** `versionCode = 1`, `versionName = "1.0"`

Para lançar atualizações futuras sem desinstalar o aplicativo dos clientes (preservando sessão e favoritos):
1. Mantenha o mesmo `applicationId` (`com.aistudio.primetvplus.rmvqzn`).
2. Incremente `versionCode` (ex.: `2`, `3`, ...) e atualize `versionName` (ex.: `"1.1"`).
3. Assine os novos APKs com **o mesmo arquivo `.jks` de release** (ou o mesmo `debug.keystore` no caso de builds de teste).

---

## 2. Pré-requisitos Gratuitos
- **JDK 17** (incluído no Android Studio ou OpenJDK).
- **Android SDK** (SDK 36 / Platform Tools via Android Studio ou `sdkmanager`).
- Nenhuma chave privada, senha ou keystore é incluída neste arquivo ZIP por segurança.

---

## 3. Como Gerar o APK DEBUG (Instalável para Testes)
A variante `debug` usa a configuração `debugConfig` em `app/build.gradle.kts` apontando para `./debug.keystore` na raiz do projeto.

Se `./debug.keystore` ainda não existir na raiz do seu ambiente local, crie uma gratuitamente com o comando:

```bash
keytool -genkey -v -keystore debug.keystore \
  -storepass android -alias androiddebugkey -keypass android \
  -keyalg RSA -keysize 2048 -validity 10000 \
  -dname "CN=Android Debug,O=Android,C=US"
```

Em seguida, gere o APK Debug:

```bash
./gradlew :app:assembleDebug
```

Arquivo gerado em:
`app/build/outputs/apk/debug/app-debug.apk`

---

## 4. Como Gerar o APK RELEASE Assinado (Distribuição Gratuita)
A variante `release` usa a configuração `release` em `app/build.gradle.kts` com variáveis de ambiente para nunca expor senhas no código.

### Passo A — Criar sua chave gratuita de assinatura (apenas uma vez)
Guarde este arquivo e as senhas em local seguro fora do repositório:

```bash
keytool -genkeypair -v -keystore my-upload-key.jks \
  -keyalg RSA -keysize 2048 -validity 10000 -alias upload
```

### Passo B — Gerar o APK Release assinado
No Linux/macOS:

```bash
export KEYSTORE_PATH="$(pwd)/my-upload-key.jks"
export STORE_PASSWORD="SUA_SENHA_DO_KEYSTORE"
export KEY_PASSWORD="SUA_SENHA_DA_CHAVE"

./gradlew :app:assembleRelease
```

No Windows (PowerShell — ou execute `gradle wrapper` caso queira gerar o `gradlew.bat` localmente):

```powershell
$env:KEYSTORE_PATH="$PWD\my-upload-key.jks"
$env:STORE_PASSWORD="SUA_SENHA_DO_KEYSTORE"
$env:KEY_PASSWORD="SUA_SENHA_DA_CHAVE"

./gradlew :app:assembleRelease
```

Arquivo gerado em:
`app/build/outputs/apk/release/app-release.apk`

---

## 5. Instalação Fora da Google Play Store
- **Android (Celular/Tablet):** Envie o `.apk` ao aparelho (download direto/site próprio/USB), toque no arquivo e autorize **"Instalar apps desconhecidos"** para o navegador ou gerenciador de arquivos.
- **Android TV:** Instale via gerenciador de arquivos/USB (ativando fontes desconhecidas nas configurações de segurança) ou via ADB:
  ```bash
  adb install -r app/build/outputs/apk/release/app-release.apk
  ```
