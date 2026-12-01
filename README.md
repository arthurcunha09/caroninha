# Caroninha

App Android para organizar caronas recorrentes de um grupo de amigos, tão simples quanto a enquete do WhatsApp:

- **Motorista:** toca em "Vou de carro", escolhe o horário e as vagas (4, ou 5 se precisar) e o app abre o WhatsApp com a mensagem pronta para o grupo.
- **Passageiro:** toca no link da mensagem e reserva a vaga. Se lotou, entra na espera (quem pediu primeiro, entra primeiro). Desistir não custa nada.
- **Quem buscar:** lista na ordem da rota, com endereço e botão de WhatsApp de cada um.
- **Chegamos:** o motorista confere quem foi e os km do trecho. Só paga quem foi no carro; ida e volta contam 2.
- **Fim do mês:** o total (gasolina + manutenção, ajustável ou desligável) é dividido na proporção das caronas de cada um, com Pix e "pago".

100% gratuito: Firebase no plano Spark (login com Google + Firestore), sem servidor próprio.

## Pastas

| Pasta | O que tem |
|---|---|
| `android/` | App em Kotlin + Jetpack Compose. Regras puras em `regras/Regras.kt`, com testes em `src/test`. |
| `firebase/firestore.rules` | Regras de acesso aos dados (copiar para o console do Firebase). |
| `docs/` | Site no GitHub Pages que abre o app pelos links do WhatsApp, e documentação. |
| `prototipo/` | Protótipo clicável em HTML usado para desenhar as telas. |

## Montar e instalar

O APK é montado pelo GitHub Actions (`.github/workflows/android.yml`) e publicado em **Releases**.
A configuração do Firebase e a chave de assinatura ficam em segredos do repositório: veja
[`docs/configurar-firebase.md`](docs/configurar-firebase.md).
