// Preenche quem responde pelo jogo nas páginas de privacidade e termos (vem do servidor).
const res = await fetch("/api/legal").catch(() => null);
const info = res?.ok ? await res.json() : {};
for (const el of document.querySelectorAll("[data-legal=operator]")) {
  el.textContent = info.operator ?? "[responsável não configurado]";
}
for (const el of document.querySelectorAll("[data-legal=email]")) {
  if (info.contactEmail) {
    const a = document.createElement("a");
    a.href = `mailto:${info.contactEmail}`;
    a.textContent = info.contactEmail;
    el.replaceChildren(a);
  } else {
    el.textContent = "[e-mail não configurado]";
  }
}
document.getElementById("draft").hidden = !!info.complete;
