# Passagem: Caroninha (app Android)

Atualizado em 01/12/2026 · versão **0.3.1** (versionCode 301).

## Objetivo (nas palavras do Arthur)

Fazer o que a enquete do WhatsApp já faz, com a mesma facilidade, mas **registrando quem foi** e
**dividindo no fim do mês** o custo de gasolina e manutenção, para o dono do carro não sair no prejuízo.
Regra de ouro: nenhuma ação dá mais trabalho que votar numa enquete.

## Decisões combinadas

- Só Android (ninguém do grupo tem iPhone). Kotlin + Compose.
- 100% gratuito: Firebase Spark (login Google + Firestore). Sem Cloud Functions, logo **sem aviso push**:
  o aviso é a própria mensagem no grupo do WhatsApp, com link.
- 1 grupo, 1 motorista (dono do carro), ~9 passageiros. Motorista não entra na divisão.
- Vagas: sempre 5; a 5ª só avisa que o carro vai apertado. Lotou → espera por ordem de pedido.
- **Só paga quem foi no carro.** Desistir nunca custa nada. Ida e volta contam 2.
- "Chegamos": o motorista confirma quem foi e os km do trecho (sugere a média das últimas 5 no mesmo sentido,
  porque a rota muda conforme quem vai). Sem "Chegamos", depois do dia conta quem estava na lista, com a km média
  (calculado na leitura, sem servidor).
- Custo do trecho = km × (gasolina ÷ consumo + manutenção por km). Manutenção: soma dos itens
  (óleo, pneus, freios, revisões; sugerido = R$ 0,15/km), valor à mão, ou desligada. Botão "voltar aos sugeridos".
- Mês: total dividido na proporção das caronas; centavos que sobram vão para quem mais andou; valor final ajustável.
  Pix copiável, "Já paguei" do passageiro e "Pago" do motorista.
- Sem endereço (o motorista já sabe). Telefone opcional, só o motorista e a própria pessoa veem (`privado/{uid}`).
- Links: o WhatsApp só deixa tocar em http(s). O app manda `arthurcunha09.github.io/caroninha/c/?g=…&r=…`;
  com App Links (assetlinks.json em `arthurcunha09.github.io`) o Android abre o app direto: **1 toque**.
  Se não abrir, a página tenta abrir o app sozinha e tem o botão de reserva.
- Fase de testes: qualquer pessoa do grupo pode pôr alguém na lista e tocar em "Chegamos" (regras do Firestore liberam).
- Toda mensagem para o grupo aparece para editar antes de abrir o WhatsApp.

## Onde está cada coisa

- Regras puras + testes: `android/app/src/main/java/br/arthur/caroninha/regras/Regras.kt`, `android/app/src/test/...`.
- Dados (contrato do Firestore no topo): `dados/Repo.kt`. Regras de acesso: `firebase/firestore.rules`.
- Telas: `ui/App.kt` (login, primeiro uso), `ui/Principal.kt` (caronas, detalhe, chegamos, mês, grupo), `ui/Base.kt`.
- Site dos links: `docs/c/`, `docs/g/`, `docs/abrir.js`. Protótipo: `prototipo/index.html`.

## Pendências

- Firebase, segredos e GitHub Pages: configurados em 01/12/2026.
- Testar no celular (lista abaixo). Depois: 2 semanas de uso real, SUS ≥ 80.
- Ideias para depois: tutorial de novidades por versão; tirar alguém do grupo; aviso push gratuito
  (ex.: Cloudflare Workers chamando o FCM).

## O que testar no celular (0.1.0)

1. Motorista: entrar com Google, criar o grupo, mandar o convite no WhatsApp.
2. Passageiro: tocar no convite, instalar, entrar no grupo com o código.
3. Motorista: "Vou de carro" → mensagem pronta no WhatsApp com os links.
4. Passageiro: tocar no link → "Abrir no Caroninha" → "Vou". Ver a vaga em até 1 s.
5. Lotar a carona e testar espera, desistir e 5ª vaga.
6. Motorista: quem buscar (ordem, WhatsApp de cada um), "Chegamos" desmarcando alguém.
7. Mês: fechar, cobrar no grupo, "Já paguei" e "Pago".
8. Grupo: mudar os itens de manutenção, desligar a manutenção, voltar aos sugeridos.

## O que mudou

- 0.3.1: escolha de conta Google aparece de novo ao trocar de conta; texto legível no modo escuro.
- 0.3.0: o app confere a última versão no GitHub (ao abrir e ao voltar para a tela) e mostra "Versão X disponível";
  "Atualizar" baixa o APK e o Android pede uma confirmação. Na 1ª vez, o Android pede para permitir que o
  Caroninha instale apps. As novidades de cada versão ficam em `android/novidades.txt` (vão para o Release).
- 0.2.0: 5ª vaga sempre aberta (só avisa "apertado"); qualquer pessoa põe alguém e confirma quem foi;
  mensagem editável antes de enviar; sem endereço; link de 1 toque (App Links).

- 0.1.1: resumo do mês fixo logo acima das abas (Caronas, Mês), sem precisar rolar. Mostra o mês que
  ainda falta fechar ou receber; depois disso, o mês atual.
- 0.1.0: primeira versão.
