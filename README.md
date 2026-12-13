# LembreteMeds

Lembrete de medicamentos com alertas locais (Tomado / Soneca), histórico e controlo de stock em comprimidos.
Duas apps nativas, cada uma na sua pasta, compiladas na nuvem com GitHub Actions.

| Plataforma | Pasta | Tecnologia | Workflow | Resultado |
|---|---|---|---|---|
| iPhone | [`ios/`](ios) | SwiftUI + SwiftData | `Build IPA` | `.ipa` (instalar com Sideloadly) |
| Android | [`android/`](android) | Kotlin + Compose + Room | `Build Android APK` | `.apk` assinado |

- Guia iPhone: [ios/README.md](ios/README.md)
- Guia Android: [android/README.md](android/README.md)

Os dados do iPhone e do Android são independentes (não se sincronizam).

## Estrutura
```
.github/workflows/   ios.yml, android.yml
ios/                 projeto SwiftUI (project.yml + código)
android/             projeto Gradle
```
