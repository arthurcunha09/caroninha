# Configurar o Firebase (uma vez, ~10 minutos)

O Caroninha guarda os dados no Firebase, no plano **Spark (gratuito, sem cartão)**.
Só o login com Google e o banco Firestore são usados: nada de Cloud Functions.

## 1. Criar o projeto

1. Abra <https://console.firebase.google.com> e crie um projeto (ex.: `caroninha`).
   Pode desligar o Google Analytics.
2. Em **Criação > Authentication > Método de login**, ative **Google**.
3. No menu da esquerda, abra **Bancos de dados e armazenamento > Firestore** (não é o "Realtime Database")
   e toque em **Criar banco de dados**: **modo de produção**, região `southamerica-east1` (São Paulo).
4. Com o banco criado, na aba **Regras** do Firestore, cole todo o arquivo [`firebase/firestore.rules`](../firebase/firestore.rules) e publique.

## 2. Registrar o app Android

1. Em **Configurações do projeto > Seus apps**, adicione um app **Android**:
   - Nome do pacote: `br.arthur.caroninha`
   - Certificado SHA-1 (a chave que assina o APK):
     `43:49:61:EF:50:BD:DA:C5:8A:DF:34:F9:E7:90:0A:7C:94:2E:05:FB`
2. Baixe o arquivo `google-services.json`.
   Ele precisa ser baixado **depois** de ativar o login com Google (senão falta o `default_web_client_id`).

## 3. Guardar os segredos no GitHub

Já feito: `CARONINHA_KEYSTORE` e `CARONINHA_KEYSTORE_SENHA` (01/12/2026). Falta só o `GOOGLE_SERVICES_JSON`.

Em **github.com/arthurcunha09/caroninha > Settings > Secrets and variables > Actions**, crie:

| Segredo | Conteúdo |
|---|---|
| `GOOGLE_SERVICES_JSON` | o `google-services.json` em base64 |
| `CARONINHA_KEYSTORE` | a chave `caroninha.p12` em base64 |
| `CARONINHA_KEYSTORE_SENHA` | a senha da chave |

A chave e a senha ficam em `C:\Users\acdp0\.caroninha\` (fora do repositório). **Guarde uma cópia**:
se ela se perder, ninguém consegue atualizar o app sem desinstalar.

Pelo terminal (PowerShell), na pasta do projeto:

```powershell
gh secret set GOOGLE_SERVICES_JSON --body ([Convert]::ToBase64String([IO.File]::ReadAllBytes("$HOME\Downloads\google-services.json")))
gh secret set CARONINHA_KEYSTORE --body ([Convert]::ToBase64String([IO.File]::ReadAllBytes("$HOME\.caroninha\caroninha.p12")))
gh secret set CARONINHA_KEYSTORE_SENHA --body (Get-Content "$HOME\.caroninha\senha.txt" -Raw)
```

## 4. Gerar o APK

Em **Actions > App Android > Run workflow**. Com os três segredos, o APK assinado aparece em
**Releases** como `Caroninha-X.Y.Z.apk`. Baixe no celular e instale (o Android pede para permitir
instalar apps do navegador).

## 5. Links do WhatsApp

Já feito: o GitHub Pages está ligado em `https://arthurcunha09.github.io/caroninha/`, e o repositório
`arthurcunha09.github.io` guarda o `.well-known/assetlinks.json`, que faz o Android abrir o app direto
pelo link (1 toque). Se o celular ainda abrir a página, ela tenta abrir o app sozinha e tem um botão de reserva.
