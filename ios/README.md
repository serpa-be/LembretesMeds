# LembreteMeds – como instalar a partir do Windows

## Parte 1 – Compilar na nuvem (GitHub, grátis)
1. Crie conta em https://github.com e depois um repositório novo (público = minutos grátis ilimitados).
2. Carregue o repositório inteiro (pastas `ios`, `android` e a oculta `.github`):
   - No site: "uploading an existing file" e arraste a pasta inteira;
   - ou com Git: `git init`, `git add .`, `git commit -m inicio`, `git remote add origin <url>`, `git push -u origin main`.
   (Garanta que o ramo se chama `main`.)
3. Separador **Actions** > **Build IPA** > **Run workflow** (ou espere: corre sozinho a cada push).
4. Quando ficar verde (5–10 min), abra a execução e descarregue **LembreteMeds-ipa** (em Artifacts). Extraia o zip: fica o `LembreteMeds.ipa`.

Se falhar, copie as últimas linhas vermelhas do log e envie-me.

## Parte 2 – Instalar no iPhone 14
1. Instale no Windows o **iTunes** e o **iCloud** a partir de apple.com (não a versão da Microsoft Store).
2. Instale o **Sideloadly**: https://sideloadly.io
3. No iPhone: Definições > Privacidade e Segurança > **Modo de Programador** (ligar; reinicia).
4. Ligue o iPhone por cabo, toque em "Confiar".
5. Sideloadly: arraste o `.ipa`, escreva o seu Apple ID, carregue em **Start** e introduza a palavra-passe.
6. No iPhone: Definições > Geral > VPN e Gestão de Dispositivos > confie no seu Apple ID.
7. Abra a app e aceite as notificações.

Com Apple ID gratuito a app expira aos 7 dias: volte a instalar com o Sideloadly (os dados mantêm-se).
Opcional: mude `pt.exemplo` no ficheiro `project.yml` para algo seu (ex.: `pt.joao`).
