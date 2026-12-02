// Abre o app Caroninha a partir de um link do WhatsApp.
// O WhatsApp só deixa tocar em links http(s); esta página converte para caroninha://
// (intent do Android) e, se o app não estiver instalado, leva para a página de download.
(function () {
  var PACOTE = "br.arthur.caroninha";
  var DOWNLOAD = "https://github.com/arthurcunha09/caroninha/releases/latest";

  function intentPara(caminho) {
    return "intent://" + caminho + "#Intent;scheme=caroninha;package=" + PACOTE +
      ";S.browser_fallback_url=" + encodeURIComponent(DOWNLOAD) + ";end";
  }

  window.prepararBotao = function (caminho, valido) {
    var botao = document.getElementById("abrir");
    var aviso = document.getElementById("aviso");
    if (!valido) {
      botao.hidden = true;
      aviso.textContent = "Link incompleto. Peça para mandarem de novo no grupo.";
      return;
    }
    var android = /android/i.test(navigator.userAgent);
    botao.href = android ? intentPara(caminho) : DOWNLOAD;
    if (!android) {
      aviso.textContent = "O Caroninha é um app para Android. Abra este link no celular.";
      return;
    }
    // Normalmente o Android já abre o app direto pelo link (sem passar por aqui).
    // Se esta página abriu, tenta abrir o app sozinha; o botão fica de reserva.
    aviso.textContent = "Abrindo o Caroninha…";
    setTimeout(function () { location.href = intentPara(caminho); }, 150);
    setTimeout(function () { aviso.textContent = "Se o app não abriu, toque no botão."; }, 2500);
  };
})();
