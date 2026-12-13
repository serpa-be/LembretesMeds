# 💊 LembreteMeds

Lembrete de medicamentos que funciona **sem internet e sem conta**: os alertas são locais, os dados ficam só no seu telemóvel.

Há duas apps nativas, uma para cada sistema, compiladas na nuvem com GitHub Actions (não precisa de Mac nem de Android Studio).

| | iPhone | Android |
|---|---|---|
| Pasta | [`ios/`](ios) | [`android/`](android) |
| Tecnologia | SwiftUI + SwiftData | Kotlin + Jetpack Compose + Room |
| Alertas | `UNUserNotificationCenter` | `AlarmManager` (alarmes exatos) |
| Workflow | **Build IPA** | **Build Android APK** |
| Resultado | `.ipa` (instalar com Sideloadly) | `.apk` assinado |
| Guia | [ios/README.md](ios/README.md) | [android/README.md](android/README.md) |

## Funcionalidades

- **Hoje**: lista das tomas do dia, com botões *Tomado* e *Soneca* e possibilidade de desfazer.
- **Medicamentos**: criar, editar e apagar, com nome, genérico e notas.
- **Horários flexíveis**: várias tomas por dia; todos os dias, dias da semana, a cada X horas ou a cada X dias.
- **Dose em comprimidos**, com decimais (por exemplo 0,5 ou 1,5).
- **Alertas fiáveis** com som, botões *Tomado* / *Soneca* na própria notificação e botão para testar o alerta em 5 segundos.
- **Histórico** de tomado, falhado e adiado.
- **Controlo de stock** (opcional, por medicamento):
  - desconta automaticamente ao marcar *Tomado* e repõe ao desfazer;
  - stock mínimo de aviso editável (20 por defeito), com indicador laranja/vermelho e notificação de stock baixo;
  - botão **Repor**, com a quantidade configurável para cada medicamento.

## Como começar

1. Faça fork ou clone deste repositório e envie-o para o seu GitHub (o ramo deve chamar-se `main`).
2. Em **Actions**, escolha o workflow da sua plataforma e carregue em **Run workflow**.
3. Quando ficar verde (5 a 10 minutos), descarregue o ficheiro em **Artifacts**.
4. Instale no telemóvel seguindo o guia da pasta correspondente.

### Android: assinatura (uma única vez)

O workflow assina o APK com uma chave fixa, para que as atualizações se instalem por cima sem perder dados.
Em **Settings > Secrets and variables > Actions** crie estes 4 segredos:

| Segredo | Conteúdo |
|---|---|
| `KEYSTORE_BASE64` | o ficheiro `.keystore` codificado em base64 |
| `KEYSTORE_PASSWORD` | palavra-passe da keystore |
| `KEY_ALIAS` | alias da chave |
| `KEY_PASSWORD` | palavra-passe da chave |

> ⚠️ Nunca coloque a keystore nem as palavras-passe no repositório. Guarde uma cópia num local seguro: sem ela, não é possível atualizar a app por cima da instalada.

## Limitações a ter em conta

- **iPhone com Apple ID gratuito**: a app expira ao fim de 7 dias e tem de ser reinstalada com o Sideloadly (os dados mantêm-se se usar o mesmo identificador). Há opções de renovação automática descritas no guia.
- **Android**: para os alertas serem fiáveis, aceite a permissão de notificações e "Alarmes e lembretes", e ponha a bateria da app em "Sem restrições".
- Os dados do iPhone e do Android **não se sincronizam**.
- Esta app é uma ajuda de lembrete e **não substitui** a indicação do médico ou do farmacêutico.

## Estrutura

```
.github/workflows/
├── ios.yml          compila o .ipa (macOS + XcodeGen)
└── android.yml      compila o .apk (Gradle + JDK 17)
ios/
├── project.yml      definição do projeto (XcodeGen)
└── LembreteMeds/    código SwiftUI
android/
├── app/             código Kotlin e recursos
└── *.gradle.kts     configuração Gradle
```

## Identificadores

- iPhone: `pt.exemplo.LembreteMeds` (altere `bundleIdPrefix` e `PRODUCT_BUNDLE_IDENTIFIER` em `ios/project.yml`, mas atenção: mudar o identificador cria uma app nova, sem os dados antigos).
- Android: `pt.exemplo.lembretemeds` (em `android/app/build.gradle.kts`).
