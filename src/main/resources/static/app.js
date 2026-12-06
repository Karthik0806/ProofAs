const $ = (selector) => document.querySelector(selector);
const profileForm = $("#profile-form");
const uploadForm = $("#upload-form");
const draftForm = $("#draft-form");
const outcomeForm = $("#outcome-form");
const dialog = $("#founder-dialog");
const authForm = $("#auth-form");

let matches = [];
let outreach = [];
let activeMatch = null;
let profileLoaded = false;
let directoryLoaded = false;
let account = null;
let signingUp = false;
let routeVersion = 0;
let selectedPreview = null;
let previewVersion = 0;

async function api(path, { method = "GET", data, form } = {}) {
  const headers = { "X-ProofAs-Request": "1" };
  if (data) headers["Content-Type"] = "application/json";
  const response = await fetch("/api" + path, {
    method, headers, body: form || (data && JSON.stringify(data))
  });
  const result = await response.json().catch(() => null);
  if (!response.ok) {
    const fallback = response.status >= 500 ? "The service is unavailable. Try again shortly." : "Check the request and try again.";
    if (response.status === 401 && !path.startsWith("/auth/")) setAccount(null);
    const error = new Error(result?.message || fallback);
    error.status = response.status;
    throw error;
  }
  return result;
}

function notice(message, error = false) {
  const box = $("#notice");
  box.textContent = message;
  box.classList.toggle("error", error);
  box.hidden = !message;
}

function feedback(message, error = false) {
  const box = $("#dialog-feedback");
  box.textContent = message;
  box.classList.toggle("error", error);
  box.hidden = !message;
}

async function run(button, action, onError = (error) => notice(error.message, true)) {
  if (button) button.disabled = true;
  try {
    await action();
  } catch (error) {
    onError(error);
  } finally {
    if (button) button.disabled = false;
  }
}

function putFields(form, values, keepEmpty = false) {
  for (const [name, value] of Object.entries(values)) {
    const field = form.elements.namedItem(name);
    if (field && (!keepEmpty || value)) field.value = value || "";
  }
}

function node(tag, text, className) {
  const element = document.createElement(tag);
  if (text) element.textContent = text;
  if (className) element.className = className;
  return element;
}

function labelPair(title, detail) {
  const box = node("div");
  box.append(node("span", title, "row-title"), node("span", detail, "row-meta"));
  return box;
}

function personCell(name, subtitle) {
  const initials = name.split(" ").slice(0, 2).map((part) => part[0]).join("");
  const cell = node("div", null, "person");
  cell.append(node("span", initials, "avatar"), labelPair(name, subtitle));
  return cell;
}

function actionButton(label, action) {
  const button = node("button", label, "button secondary");
  button.type = "button";
  button.addEventListener("click", action);
  return button;
}

function renderMatches() {
  const sector = $("#sector");
  const selectedSector = sector.value;
  const categories = [...new Set(matches.map((match) => match.founder.sector))].sort();
  sector.replaceChildren(new Option("All sectors", ""), ...categories.map((category) => new Option(category, category)));
  sector.value = categories.includes(selectedSector) ? selectedSector : "";

  const search = $("#search").value.trim().toLowerCase();
  const matchedOnly = $("#match-filter").value === "matched";
  const filtered = matches.filter(({ founder, evidence, score }) => {
    const fields = [founder.name, founder.role, founder.startupName, founder.indiaBase,
      ...founder.founderTags, ...founder.startupTags, ...evidence.map((item) => item.value)];
    return (!matchedOnly || score > 0) && (!sector.value || sector.value === founder.sector)
      && fields.join(" ").toLowerCase().includes(search);
  });

  const companyCount = new Set(matches.map((match) => match.founder.startupName)).size;
  $("#result-count").textContent = filtered.length + " of " + matches.length + " founders · " + companyCount + " startups";
  const list = $("#founder-list");
  list.replaceChildren();
  if (!filtered.length) {
    list.append(node("p", "No founders match the current filters.", "empty"));
    return;
  }
  for (const match of filtered) {
    const { founder, evidence, score } = match;
    const row = node("article", null, "list-row");
    const company = labelPair(founder.startupName, founder.indiaBase + " · " + founder.sector);
    company.className = "startup";
    const fit = node("div", null, "row-evidence");
    if (evidence.length) {
      fit.append(node("span", evidence[0].value, "evidence-label"),
        node("span", score + " match points · " + evidence[0].kind, "row-meta"));
    } else {
      fit.append(node("span", "No profile overlap", "row-meta"));
    }
    row.append(personCell(founder.name, founder.role), company, fit,
      actionButton("View founder", () => showFounder(match)));
    list.append(row);
  }
}

const deliveryLabel = { DRAFT: "Draft", SENDING: "Sending", TEST_SENT: "Test sent", CHECK_INBOX: "Needs review" };
const outcomeLabel = { NONE: "No follow-up yet", REPLIED: "Replied", CALL_BOOKED: "Call booked", CLOSED: "Closed" };

function renderTracker() {
  const list = $("#outreach-list");
  list.replaceChildren();
  if (!outreach.length) {
    const box = node("p", "Your saved drafts and test sends will appear here. ", "empty");
    const link = node("a", "Find a founder");
    link.href = "#discover";
    box.append(link);
    list.append(box);
    return;
  }
  for (const entry of outreach) {
    const match = matches.find(({ founder }) => founder.id === entry.founderId);
    const row = node("article", null, "list-row");
    const subject = labelPair(entry.subject, new Date(entry.sentAt || entry.updatedAt).toLocaleString());
    subject.className = "startup";
    const state = node("div", null, "row-evidence");
    state.append(
      node("span", deliveryLabel[entry.deliveryStatus], "evidence-label" + (entry.deliveryStatus === "TEST_SENT" ? " delivery-ok" : "")),
      node("span", outcomeLabel[entry.outcome], "row-meta"));
    row.append(personCell(entry.founderName, entry.startupName), subject, state);
    if (match) row.append(actionButton("Open", () => showFounder(match)));
    list.append(row);
  }
}

function renderInbox() {
  const entries = outreach.filter((entry) => entry.attemptId);
  const list = $("#inbox-list");
  list.replaceChildren();
  for (const entry of entries) {
    const button = node("button", null, "inbox-item");
    button.type = "button";
    button.setAttribute("aria-pressed", String(selectedPreview === entry.founderId));
    button.append(node("span", entry.subject, "row-title"),
      node("span", entry.founderName + " · " + deliveryLabel[entry.deliveryStatus], "row-meta"));
    button.addEventListener("click", () => openPreview(entry.founderId, true));
    list.append(button);
  }
  if (!entries.length) list.append(node("p", "No test emails yet.", "empty"));
  return entries;
}

async function openPreview(founderId, focus = false) {
  const version = ++previewVersion;
  selectedPreview = founderId;
  renderInbox();
  const title = $("#email-title");
  const status = $("#inbox-feedback");
  const details = $("#email-content");
  const refresh = $("#inbox-refresh");
  title.textContent = "Message preview";
  details.hidden = true;
  refresh.hidden = !founderId;
  status.classList.remove("error");
  if (!founderId) {
    status.textContent = "Send a test from a founder’s profile to see it here.";
    return;
  }

  status.textContent = "Checking Mailpit…";
  if (focus) title.focus();
  try {
    const captured = await api("/outreach/" + encodeURIComponent(founderId) + "/preview");
    if (version !== previewVersion) return;
    title.textContent = captured.subject;
    $("#email-to").textContent = "To " + captured.recipient;
    $("#email-body").textContent = captured.body;
    status.textContent = "Captured by Mailpit";
    details.hidden = false;
  } catch (error) {
    if (version !== previewVersion) return;
    status.textContent = error.message;
    status.classList.toggle("error", error.status !== 404);
  }
}

function setAccount(value) {
  account = value;
  ++routeVersion;
  ++previewVersion;
  $("#account").hidden = !value;
  $("#navigation").hidden = !value;
  $("#auth").hidden = Boolean(value);
  $("#account-email").textContent = value?.email || "";
  authForm.reset();
  if (value) return;
  if (dialog.open) dialog.close();
  activeMatch = null;
  selectedPreview = null;
  profileLoaded = false;
  directoryLoaded = false;
  matches = [];
  outreach = [];
  for (const form of [profileForm, uploadForm, draftForm, outcomeForm]) form.reset();
  for (const id of ["#founder-list", "#outreach-list", "#inbox-list", "#email-to", "#email-body"]) {
    $(id).replaceChildren();
  }
  $("#search").value = "";
  $("#sector").value = "";
  $("#match-filter").value = "";
  document.querySelectorAll(".view").forEach((view) => { view.hidden = true; });
}

async function route() {
  if (!account) return;
  const version = ++routeVersion;
  const requested = location.hash.slice(1);
  const page = ["profile", "discover", "tracker", "inbox"].includes(requested) ? requested : "profile";
  document.querySelectorAll(".view").forEach((view) => { view.hidden = view.id !== page; });
  document.querySelectorAll("nav a").forEach((link) => {
    if (link.hash === "#" + page) link.setAttribute("aria-current", "page");
    else link.removeAttribute("aria-current");
  });
  if (page !== "inbox") ++previewVersion;

  try {
    if (!profileLoaded) {
      const profile = await api("/profile");
      if (version !== routeVersion) return;
      putFields(profileForm, profile);
      profileLoaded = true;
    }
    if (page === "discover" || page === "tracker") {
      if (!directoryLoaded) {
        const directory = await api("/matches");
        if (version !== routeVersion) return;
        matches = directory;
        directoryLoaded = true;
        renderMatches();
      }
    }
    if (page !== "profile") {
      const entries = await api("/outreach");
      if (version !== routeVersion) return;
      outreach = entries;
      renderTracker();
      if (page === "inbox") {
        const attempts = renderInbox();
        const next = attempts.find((item) => item.founderId === selectedPreview) || attempts[0];
        await openPreview(next?.founderId);
      }
    }
  } catch (error) {
    if (version === routeVersion || !account) notice(error.message, true);
  }
}

function showFounder(match) {
  activeMatch = match;
  const { founder, evidence } = match;
  const entry = outreach.find((item) => item.founderId === founder.id);

  $("#dialog-title").textContent = founder.name;
  $("#dialog-subtitle").textContent = founder.role + " · " + founder.startupName + " · " + founder.indiaBase;
  $("#bio-text").textContent = founder.experience;
  $("#bio-education").textContent = founder.education ? "Education: " + founder.education : "";
  $("#bio-education").hidden = !founder.education;
  $("#bio-focus").textContent = "Company focus: " + founder.focus + ".";
  $("#founder-source").href = founder.founderSource;
  $("#startup-source").href = founder.startupSource;
  $("#evidence").replaceChildren(...evidence.map((item) =>
    node("span", item.kind + " · " + item.value + " (+" + item.points + ")", "evidence-label")));
  if (!evidence.length) $("#evidence").append(node("span", "No profile overlap found.", "help"));

  draftForm.reset();
  outcomeForm.reset();
  draftForm.hidden = !entry;
  $("#generate").hidden = Boolean(entry);
  const locked = entry && entry.deliveryStatus !== "DRAFT";
  for (const field of [draftForm.elements.subject, draftForm.elements.body]) field.readOnly = Boolean(locked);
  $(".dialog-actions").hidden = Boolean(locked);
  $("#open-preview").hidden = !entry?.attemptId;

  outcomeForm.hidden = !entry || !["TEST_SENT", "CHECK_INBOX"].includes(entry.deliveryStatus);
  if (entry) {
    putFields(draftForm, entry);
    putFields(outcomeForm, entry);
  }
  const messages = {
    TEST_SENT: "Mailpit accepted your test email.",
    CHECK_INBOX: "SMTP did not confirm delivery. Check the test preview.",
    SENDING: "The test send is in progress. Check the preview for a captured copy."
  };
  feedback(messages[entry?.deliveryStatus] || "");
  if (!dialog.open) dialog.showModal();
}

$("#example").addEventListener("click", () => {
  putFields(profileForm, {
    name: "Riya Rao", education: "IIT Bombay", experience: "Worked on a student developer-tools project",
    skills: "Java, Spring Boot, PostgreSQL, GraphQL, API development, Testing automation",
    interests: "Developer tools, payments, data infrastructure",
    project: "I built a Spring Boot API for tracking campus events and added integration tests.",
    goal: "backend engineering internships"
  });
  notice("Sample loaded. Save the profile to see ranked founders.");
});

profileForm.addEventListener("submit", (event) => {
  event.preventDefault();
  run(event.submitter, async () => {
    await api("/profile", { method: "PUT", data: Object.fromEntries(new FormData(profileForm)) });
    directoryLoaded = false;
    notice("Profile saved.");
    if (location.hash === "#discover") await route();
    else location.hash = "discover";
  });
});

uploadForm.addEventListener("submit", (event) => {
  event.preventDefault();
  run(event.submitter, async () => {
    const facts = await api("/resume", { method: "POST", form: new FormData(uploadForm) });
    putFields(profileForm, facts, true);
    notice("Résumé read. Check the extracted fields before saving.");
  });
});

$("#search").addEventListener("input", renderMatches);
$("#sector").addEventListener("change", renderMatches);
$("#match-filter").addEventListener("change", renderMatches);
$("#open-preview").addEventListener("click", () => {
  selectedPreview = activeMatch.founder.id;
  dialog.close();
  if (location.hash === "#inbox") route();
  else location.hash = "inbox";
});
$("#inbox-refresh").addEventListener("click", () => openPreview(selectedPreview));
$(".close-dialog").addEventListener("click", () => dialog.close());

$("#generate").addEventListener("click", (event) => {
  const match = activeMatch;
  run(event.currentTarget, async () => {
    const draft = await api("/founders/" + match.founder.id + "/draft");
    if (activeMatch !== match || !dialog.open) return;
    putFields(draftForm, draft);
    draftForm.hidden = false;
    $("#generate").hidden = true;
    feedback("");
    draftForm.elements.subject.focus();
  }, (error) => feedback(error.message, true));
});

function updateDraft(button, action) {
  if (!draftForm.reportValidity()) return;
  const match = activeMatch;
  const owner = account;
  const data = Object.fromEntries(new FormData(draftForm));
  for (const control of $(".dialog-actions").querySelectorAll("button")) control.disabled = true;
  run(button, async () => {
    const path = "/outreach/" + match.founder.id;
    const entry = await api(path + (action === "send" ? "/send-test" : ""),
      { method: action === "send" ? "POST" : "PUT", data });
    if (owner !== account) return;
    outreach = [entry, ...outreach.filter((item) => item.founderId !== entry.founderId)];
    renderTracker();
    if (activeMatch === match && dialog.open) {
      showFounder(match);
      if (action === "save") feedback("Draft saved.");
    }
  }, (error) => feedback(error.message, true)).finally(() => {
    for (const control of $(".dialog-actions").querySelectorAll("button")) control.disabled = false;
  });
}

$("#save-draft").addEventListener("click", (event) => updateDraft(event.currentTarget, "save"));
draftForm.addEventListener("submit", (event) => {
  event.preventDefault();
  updateDraft(event.submitter, "send");
});
outcomeForm.addEventListener("submit", (event) => {
  event.preventDefault();
  const match = activeMatch;
  const owner = account;
  run(event.submitter, async () => {
    const entry = await api("/outreach/" + match.founder.id + "/outcome",
      { method: "PUT", data: Object.fromEntries(new FormData(outcomeForm)) });
    if (owner !== account) return;
    outreach = [entry, ...outreach.filter((item) => item.founderId !== entry.founderId)];
    renderTracker();
    if (activeMatch === match && dialog.open) feedback("Outcome saved.");
  }, (error) => feedback(error.message, true));
});

$("#auth-toggle").addEventListener("click", () => {
  signingUp = !signingUp;
  const label = signingUp ? "Create an account" : "Sign in";
  $("#auth-title").textContent = label;
  $("#auth-submit").textContent = label;
  $("#auth-prompt").textContent = signingUp ? "Already have an account?" : "New to ProofAs?";
  $("#auth-toggle").textContent = signingUp ? "Sign in" : "Create an account";
  $("#password-help").hidden = !signingUp;
  authForm.elements.password.minLength = signingUp ? 12 : 0;
  authForm.elements.password.autocomplete = signingUp ? "new-password" : "current-password";
  notice("");
});

authForm.addEventListener("submit", (event) => {
  event.preventDefault();
  run(event.submitter, async () => {
    const data = Object.fromEntries(new FormData(authForm));
    const value = await api(signingUp ? "/auth/signup" : "/auth/login", { method: "POST", data });
    notice("");
    setAccount(value);
    await route();
  });
});

$("#logout").addEventListener("click", (event) => {
  run(event.currentTarget, async () => {
    await api("/auth/logout", { method: "POST" });
    setAccount(null);
    notice("");
  });
});

window.addEventListener("hashchange", route);
async function start() {
  try {
    setAccount(await api("/auth/session"));
    await route();
  } catch (error) {
    setAccount(null);
    if (error.status !== 401) notice(error.message, true);
  }
}
start();
