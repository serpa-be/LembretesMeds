# LembreteMeds – versão Android (Galaxy S26 FE)

Esta pasta junta-se ao repositório que já tem (a versão do iPhone fica como está).
Fica assim: `android/` (a app) e `.github/workflows/android.yml` (a compilação).

## 1. Enviar para o GitHub
1. Extraia o zip por cima da pasta do seu repositório (inclui a pasta oculta `.github`).
2. Faça `git add .`, `git commit -m "android"` e `git push`. Ou, no site do GitHub,
   **Add file > Upload files** e arraste a pasta `android` e a pasta `.github`.

## 2. Criar os 4 segredos (uma única vez)
Abra o ficheiro **SEGREDOS-GITHUB.txt** (que NÃO vai para o repositório).
No GitHub: **Settings > Secrets and variables > Actions > New repository secret**
e crie `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS` e `KEY_PASSWORD`.

Estes segredos são a "assinatura" da sua app. Têm de ser sempre os mesmos: é isso que
permite atualizar a app por cima, sem perder os medicamentos.

## 3. Compilar
**Actions > Build Android APK > Run workflow**. Demora 5 a 10 minutos.
Quando ficar verde, abra a execução e descarregue **LembreteMeds-apk** (zip com o `.apk`).
Se falhar, copie as últimas linhas vermelhas do registo e envie-as.

## 4. Instalar no telemóvel
1. Passe o `.apk` para o telemóvel (cabo, Google Drive, email) e toque nele.
2. Permita "Instalar apps desconhecidas" para a app que abriu o ficheiro.
3. Se o Google Play Protect avisar, escolha "Instalar mesmo assim".
4. Samsung: se o **Auto Blocker** estiver ligado, pode bloquear a instalação. Desligue-o
   temporariamente em Definições > Segurança e privacidade.
5. Abra a app e aceite as notificações.

Para atualizar: compile de novo e instale o novo `.apk` por cima. Não desinstale a app.

## 5. Para os alertas serem fiáveis
- Definições > Aplicações > Medicamentos > Bateria: **Sem restrições**.
- Não use "Forçar paragem" na app: o Android cancela os alarmes até a abrir outra vez.
- Na app, em Medicamentos, use **Testar alerta com som (5 s)** com o ecrã bloqueado.
- Se o som falhar: interruptor de silêncio/volume de notificações, Não incomodar,
  e o botão **Som das notificações** (abre as definições do canal).

Os dados do Android e do iPhone são independentes (não se sincronizam).
