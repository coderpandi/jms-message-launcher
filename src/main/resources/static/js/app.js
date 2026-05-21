const pageMeta = {
    defaults: {
        title: "Defaults",
        description: "Configure the shared default settings used to prefill environment definitions."
    },
    environments: {
        title: "Environments",
        description: "Maintain environment-specific connection settings while starting from the shared defaults."
    },
    messages: {
        title: "Messages",
        description: "Maintain reusable message definitions, generated payload file names, default headers, and default bodies."
    },
    sender: {
        title: "Sender",
        description: "Load an environment and message, adjust the populated values, and review the send flow."
    }
};

const state = {
    defaults: null,
    environments: [],
    messages: [],
    editingEnvironmentName: null,
    editingMessageName: null
};

document.addEventListener("DOMContentLoaded", () => {
    initializeApp().catch((error) => {
        console.error(error);
        setStatus("defaults-status", "Unable to load application data.", true);
        setStatus("environment-form-status", "Unable to load application data.", true);
        setStatus("message-form-status", "Unable to load application data.", true);
        setStatus("sender-status", "Unable to load application data.", true);
    });
});

async function initializeApp() {
    bindNavigation();
    bindDefaultsForm();
    bindEnvironmentPage();
    bindMessagePage();
    bindSenderPage();
    await loadInitialData();
    showPage("defaults");
}

async function loadInitialData() {
    const [defaults, environments, messages] = await Promise.all([
        fetchJson("/api/defaults"),
        fetchJson("/api/environments"),
        fetchJson("/api/messages")
    ]);

    state.defaults = defaults;
    state.environments = environments;
    state.messages = messages;

    populateDefaultsForm();
    resetEnvironmentForm();
    renderEnvironmentTable();
    resetSenderEnvironmentFields();
    populateSenderEnvironmentSelect();
    resetMessageForm();
    renderMessageTable();
    resetSenderMessageFields();
    populateSenderMessageSelect();
}

function bindNavigation() {
    document.querySelectorAll(".nav-link").forEach((button) => {
        button.addEventListener("click", () => showPage(button.dataset.page));
    });
}

function showPage(pageName) {
    document.querySelectorAll(".nav-link").forEach((button) => {
        button.classList.toggle("active", button.dataset.page === pageName);
    });

    document.querySelectorAll(".page-section").forEach((section) => {
        section.classList.toggle("active", section.id === `page-${pageName}`);
    });

    document.getElementById("page-title").textContent = pageMeta[pageName].title;
    document.getElementById("page-description").textContent = pageMeta[pageName].description;
}

function bindDefaultsForm() {
    document.getElementById("defaults-form").addEventListener("submit", async (event) => {
        event.preventDefault();
        const payload = {
            providerUrl: document.getElementById("default-provider-url").value.trim(),
            jndiFactory: document.getElementById("default-jndi-factory").value.trim(),
            jmsFactory: document.getElementById("default-jms-factory").value.trim(),
            messageSavePath: document.getElementById("default-message-save-path").value.trim()
        };

        try {
            const response = await fetchJson("/api/defaults", {
                method: "POST",
                headers: { "Content-Type": "application/json" },
                body: JSON.stringify(payload)
            });

            state.defaults = await fetchJson("/api/defaults");
            populateDefaultsForm();
            resetEnvironmentForm();
            renderEnvironmentTable();

            if (document.getElementById("sender-environment").value) {
                await handleSenderEnvironmentChange();
            } else {
                resetSenderEnvironmentFields();
            }

            setStatus("defaults-status", response.message || "Defaults saved successfully.");
        } catch (error) {
            console.error(error);
            setStatus("defaults-status", "Unable to save defaults.", true);
        }
    });
}

function bindEnvironmentPage() {
    document.getElementById("environment-form").addEventListener("submit", async (event) => {
        event.preventDefault();

        const payload = {
            name: document.getElementById("environment-name").value.trim(),
            providerUrl: document.getElementById("environment-provider-url").value.trim(),
            jndiFactory: document.getElementById("environment-jndi-factory").value.trim(),
            jmsFactory: document.getElementById("environment-jms-factory").value.trim(),
            username: document.getElementById("environment-username").value.trim(),
            password: document.getElementById("environment-password").value
        };

        const isEditing = Boolean(state.editingEnvironmentName);
        const endpoint = isEditing
            ? `/api/environments/${encodeURIComponent(state.editingEnvironmentName)}`
            : "/api/environments";
        const method = isEditing ? "PUT" : "POST";

        try {
            const response = await fetchJson(endpoint, {
                method,
                headers: { "Content-Type": "application/json" },
                body: JSON.stringify(payload)
            });

            await reloadEnvironments(payload.name);
            resetEnvironmentForm();
            setStatus("environment-table-status", "");
            setStatus("environment-form-status", response.message || "Environment saved successfully.");
        } catch (error) {
            console.error(error);
            setStatus("environment-form-status", error.message || "Unable to save environment.", true);
        }
    });

    document.getElementById("environment-reset").addEventListener("click", () => {
        resetEnvironmentForm();
        setStatus("environment-form-status", "Environment form reset to defaults.");
    });
}

function bindMessagePage() {
    document.getElementById("message-form").addEventListener("submit", async (event) => {
        event.preventDefault();

        const payload = {
            name: document.getElementById("message-name").value.trim(),
            queueJndiName: document.getElementById("message-queue-jndi-name").value.trim(),
            payloadFileName: document.getElementById("message-payload-file-name").value.trim(),
            defaultHeaders: collectHeaders("message-headers-body"),
            defaultMessageBody: document.getElementById("message-body").value
        };

        const isEditing = Boolean(state.editingMessageName);
        const endpoint = isEditing
            ? `/api/messages/${encodeURIComponent(state.editingMessageName)}`
            : "/api/messages";
        const method = isEditing ? "PUT" : "POST";

        try {
            const response = await fetchJson(endpoint, {
                method,
                headers: { "Content-Type": "application/json" },
                body: JSON.stringify(payload)
            });

            await reloadMessages(payload.name);
            resetMessageForm();
            setStatus("message-table-status", "");
            setStatus("message-form-status", response.message || "Message saved successfully.");
        } catch (error) {
            console.error(error);
            setStatus("message-form-status", error.message || "Unable to save message.", true);
        }
    });

    document.getElementById("message-add-header").addEventListener("click", () => {
        appendHeaderRow("message-headers-body");
    });

    document.getElementById("message-name").addEventListener("input", () => {
        syncGeneratedPayloadFileName();
    });

    document.getElementById("message-reset").addEventListener("click", () => {
        resetMessageForm();
        setStatus("message-form-status", "Message form reset.");
    });
}

function bindSenderPage() {
    document.getElementById("sender-environment").addEventListener("change", handleSenderEnvironmentChange);
    document.getElementById("sender-message").addEventListener("change", handleSenderMessageChange);
    document.getElementById("sender-add-header").addEventListener("click", () => {
        appendHeaderRow("sender-headers-body");
    });

    const senderForm = document.getElementById("sender-form");
    const senderSubmitButton = senderForm.querySelector('button[type="submit"]');

    senderForm.addEventListener("submit", async (event) => {
        event.preventDefault();
        const payloadFileName = document.getElementById("sender-payload-file-name").textContent.trim();
        const payload = {
            environmentName: document.getElementById("sender-environment").value,
            messageName: document.getElementById("sender-message").value,
            providerUrl: document.getElementById("sender-provider-url").value.trim(),
            jndiFactory: document.getElementById("sender-jndi-factory").value.trim(),
            jmsFactory: document.getElementById("sender-jms-factory").value.trim(),
            queueJndiName: document.getElementById("sender-queue-jndi-name").value.trim(),
            payloadFileName: payloadFileName === "Select a message" ? "" : payloadFileName,
            correlationId: document.getElementById("sender-correlation-id").value.trim(),
            headers: collectHeaders("sender-headers-body"),
            messageBody: document.getElementById("sender-message-body").value
        };

        setStatus("sender-status", "Sending message...");
        senderSubmitButton.disabled = true;

        try {
            const response = await fetchJson("/api/send", {
                method: "POST",
                headers: { "Content-Type": "application/json" },
                body: JSON.stringify(payload)
            });

            setStatus("sender-status", response.message || "Message sent successfully.");
        } catch (error) {
            console.error(error);
            setStatus("sender-status", error.message || "Message send failed.", true);
        } finally {
            senderSubmitButton.disabled = false;
        }
    });
}

function populateDefaultsForm() {
    document.getElementById("default-provider-url").value = state.defaults.providerUrl;
    document.getElementById("default-jndi-factory").value = state.defaults.jndiFactory;
    document.getElementById("default-jms-factory").value = state.defaults.jmsFactory;
    document.getElementById("default-message-save-path").value = state.defaults.messageSavePath;
}

function resetEnvironmentForm() {
    state.editingEnvironmentName = null;
    document.getElementById("environment-name").value = "";
    document.getElementById("environment-provider-url").value = state.defaults.providerUrl;
    document.getElementById("environment-jndi-factory").value = state.defaults.jndiFactory;
    document.getElementById("environment-jms-factory").value = state.defaults.jmsFactory;
    document.getElementById("environment-username").value = "";
    document.getElementById("environment-password").value = "";
    document.getElementById("environment-submit").textContent = "Add Environment";
}

function populateEnvironmentForm(environment) {
    state.editingEnvironmentName = environment.name;
    document.getElementById("environment-name").value = environment.name;
    document.getElementById("environment-provider-url").value = environment.providerUrl || state.defaults.providerUrl;
    document.getElementById("environment-jndi-factory").value = environment.jndiFactory || state.defaults.jndiFactory;
    document.getElementById("environment-jms-factory").value = environment.jmsFactory || state.defaults.jmsFactory;
    document.getElementById("environment-username").value = environment.username || "";
    document.getElementById("environment-password").value = environment.password || "";
    document.getElementById("environment-submit").textContent = "Save Environment";
}

function renderEnvironmentTable() {
    const tableBody = document.getElementById("environment-table-body");
    tableBody.innerHTML = "";

    state.environments.forEach((environment) => {
        const row = document.createElement("tr");

        const nameCell = document.createElement("td");
        const nameButton = document.createElement("button");
        nameButton.type = "button";
        nameButton.className = "link-button";
        nameButton.textContent = environment.name;
        nameButton.addEventListener("click", () => {
            populateEnvironmentForm(environment);
            showPage("environments");
            setStatus("environment-form-status", `Loaded "${environment.name}" into the form for editing.`);
        });
        nameCell.appendChild(nameButton);

        const providerUrlCell = document.createElement("td");
        providerUrlCell.textContent = environment.providerUrl || state.defaults.providerUrl;

        const usernameCell = document.createElement("td");
        usernameCell.textContent = environment.username || "";

        const deleteCell = document.createElement("td");
        const deleteButton = document.createElement("button");
        deleteButton.type = "button";
        deleteButton.className = "danger";
        deleteButton.textContent = "Delete";
        deleteButton.addEventListener("click", async () => {
            const shouldDelete = window.confirm(`Delete environment "${environment.name}"?`);
            if (!shouldDelete) {
                return;
            }

            try {
                const response = await fetchJson(`/api/environments/${encodeURIComponent(environment.name)}`, {
                    method: "DELETE"
                });

                if (state.editingEnvironmentName === environment.name) {
                    resetEnvironmentForm();
                }

                await reloadEnvironments();
                setStatus("environment-form-status", "");
                setStatus("environment-table-status", response.message || "Environment deleted successfully.");
            } catch (error) {
                console.error(error);
                setStatus("environment-table-status", error.message || "Unable to delete environment.", true);
            }
        });
        deleteCell.appendChild(deleteButton);

        row.append(nameCell, providerUrlCell, usernameCell, deleteCell);
        tableBody.appendChild(row);
    });
}

async function reloadEnvironments(preferredEnvironmentName = "") {
    const selectedEnvironment = preferredEnvironmentName || document.getElementById("sender-environment")?.value || "";
    state.environments = await fetchJson("/api/environments");
    renderEnvironmentTable();
    populateSenderEnvironmentSelect(selectedEnvironment);
}

function resetMessageForm() {
    state.editingMessageName = null;
    document.getElementById("message-name").value = "";
    document.getElementById("message-queue-jndi-name").value = "";
    document.getElementById("message-payload-file-name").value = "";
    document.getElementById("message-body").value = "";
    document.getElementById("message-submit").textContent = "Add Message";
    setHeaderRows("message-headers-body", [{ key: "", value: "" }]);
}

function populateMessageForm(message) {
    state.editingMessageName = message.name;
    document.getElementById("message-name").value = message.name;
    document.getElementById("message-queue-jndi-name").value = message.queueJndiName;
    document.getElementById("message-payload-file-name").value = message.payloadFileName;
    document.getElementById("message-body").value = message.defaultMessageBody;
    document.getElementById("message-submit").textContent = "Save Message";
    setHeaderRows("message-headers-body", message.defaultHeaders);
}

function renderMessageTable() {
    const tableBody = document.getElementById("message-table-body");
    tableBody.innerHTML = "";

    state.messages.forEach((message) => {
        const row = document.createElement("tr");

        const nameCell = document.createElement("td");
        const nameButton = document.createElement("button");
        nameButton.type = "button";
        nameButton.className = "link-button";
        nameButton.textContent = message.name;
        nameButton.addEventListener("click", async () => {
            const fullMessage = await fetchJson(`/api/messages/${encodeURIComponent(message.name)}`);
            populateMessageForm(fullMessage);
            showPage("messages");
            setStatus("message-form-status", `Loaded "${message.name}" into the form for editing.`);
        });
        nameCell.appendChild(nameButton);

        const queueCell = document.createElement("td");
        queueCell.textContent = message.queueJndiName;

        const payloadCell = document.createElement("td");
        payloadCell.textContent = message.payloadFileName;

        const deleteCell = document.createElement("td");
        const deleteButton = document.createElement("button");
        deleteButton.type = "button";
        deleteButton.className = "danger";
        deleteButton.textContent = "Delete";
        deleteButton.addEventListener("click", async () => {
            const shouldDelete = window.confirm(`Delete message "${message.name}"?`);
            if (!shouldDelete) {
                return;
            }

            try {
                const response = await fetchJson(`/api/messages/${encodeURIComponent(message.name)}`, {
                    method: "DELETE"
                });

                if (state.editingMessageName === message.name) {
                    resetMessageForm();
                }

                await reloadMessages();
                setStatus("message-form-status", "");
                setStatus("message-table-status", response.message || "Message deleted successfully.");
            } catch (error) {
                console.error(error);
                setStatus("message-table-status", error.message || "Unable to delete message.", true);
            }
        });
        deleteCell.appendChild(deleteButton);

        row.append(nameCell, queueCell, payloadCell, deleteCell);
        tableBody.appendChild(row);
    });
}

async function reloadMessages(preferredMessageName = "") {
    const selectedMessage = preferredMessageName || document.getElementById("sender-message")?.value || "";
    state.messages = await fetchJson("/api/messages");
    renderMessageTable();
    populateSenderMessageSelect(selectedMessage);
}

function populateSenderEnvironmentSelect(selectedEnvironmentName = "") {
    const select = document.getElementById("sender-environment");
    select.innerHTML = "";

    const placeholderOption = document.createElement("option");
    placeholderOption.value = "";
    placeholderOption.textContent = "Select an environment";
    select.appendChild(placeholderOption);

    state.environments.forEach((environment) => {
        const option = document.createElement("option");
        option.value = environment.name;
        option.textContent = environment.name;
        select.appendChild(option);
    });

    if (selectedEnvironmentName && state.environments.some((environment) => environment.name === selectedEnvironmentName)) {
        select.value = selectedEnvironmentName;
        handleSenderEnvironmentChange();
        return;
    }

    select.value = "";
    handleSenderEnvironmentChange();
}

function populateSenderMessageSelect(selectedMessageName = "") {
    const select = document.getElementById("sender-message");
    select.innerHTML = "";

    const placeholderOption = document.createElement("option");
    placeholderOption.value = "";
    placeholderOption.textContent = "Select a message";
    select.appendChild(placeholderOption);

    state.messages.forEach((message) => {
        const option = document.createElement("option");
        option.value = message.name;
        option.textContent = message.name;
        select.appendChild(option);
    });

    if (selectedMessageName && state.messages.some((message) => message.name === selectedMessageName)) {
        select.value = selectedMessageName;
        handleSenderMessageChange();
        return;
    }

    select.value = "";
    handleSenderMessageChange();
}

async function handleSenderEnvironmentChange() {
    const selectedName = document.getElementById("sender-environment").value;

    if (!selectedName) {
        resetSenderEnvironmentFields();
        return;
    }

    const environment = await fetchJson(`/api/environments/${encodeURIComponent(selectedName)}/resolved`);
    document.getElementById("sender-provider-url").value = environment.providerUrl;
    document.getElementById("sender-jndi-factory").value = environment.jndiFactory;
    document.getElementById("sender-jms-factory").value = environment.jmsFactory;
}

async function handleSenderMessageChange() {
    const selectedName = document.getElementById("sender-message").value;

    if (!selectedName) {
        resetSenderMessageFields();
        return;
    }

    const message = await fetchJson(`/api/messages/${encodeURIComponent(selectedName)}`);
    document.getElementById("sender-queue-jndi-name").value = message.queueJndiName;
    document.getElementById("sender-payload-file-name").textContent = message.payloadFileName;
    document.getElementById("sender-message-body").value = message.defaultMessageBody;
    setHeaderRows("sender-headers-body", message.defaultHeaders);
}

function syncGeneratedPayloadFileName() {
    const messageName = document.getElementById("message-name").value;
    document.getElementById("message-payload-file-name").value = generatePayloadFileName(messageName);
}

function generatePayloadFileName(messageName) {
    const compactName = messageName
        .replace(/\s+/g, "")
        .replace(/[^A-Za-z0-9_-]/g, "");

    return compactName ? `${compactName}.xml` : "";
}

function resetSenderEnvironmentFields() {
    document.getElementById("sender-provider-url").value = state.defaults?.providerUrl || "";
    document.getElementById("sender-jndi-factory").value = state.defaults?.jndiFactory || "";
    document.getElementById("sender-jms-factory").value = state.defaults?.jmsFactory || "";
}

function resetSenderMessageFields() {
    document.getElementById("sender-queue-jndi-name").value = "";
    document.getElementById("sender-payload-file-name").textContent = "Select a message";
    document.getElementById("sender-message-body").value = "";
    setHeaderRows("sender-headers-body", [{ key: "", value: "" }]);
}

function setHeaderRows(tableBodyId, headers) {
    const tableBody = document.getElementById(tableBodyId);
    tableBody.innerHTML = "";

    const safeHeaders = headers && headers.length > 0 ? headers : [{ key: "", value: "" }];
    safeHeaders.forEach((header) => appendHeaderRow(tableBodyId, header));
}

function appendHeaderRow(tableBodyId, header = { key: "", value: "" }) {
    const tableBody = document.getElementById(tableBodyId);
    const row = document.createElement("tr");

    const keyCell = document.createElement("td");
    const keyInput = document.createElement("input");
    keyInput.type = "text";
    keyInput.value = header.key ?? "";
    keyInput.placeholder = "Header key";
    keyInput.className = "header-key";
    keyCell.appendChild(keyInput);

    const valueCell = document.createElement("td");
    const valueInput = document.createElement("input");
    valueInput.type = "text";
    valueInput.value = header.value ?? "";
    valueInput.placeholder = "Header value";
    valueInput.className = "header-value";
    valueCell.appendChild(valueInput);

    row.append(keyCell, valueCell);
    tableBody.appendChild(row);
}

function collectHeaders(tableBodyId) {
    return Array.from(document.querySelectorAll(`#${tableBodyId} tr`))
        .map((row) => ({
            key: row.querySelector(".header-key")?.value.trim() || "",
            value: row.querySelector(".header-value")?.value.trim() || ""
        }))
        .filter((header) => header.key || header.value);
}

function setStatus(elementId, message, isError = false) {
    const element = document.getElementById(elementId);
    element.textContent = message;
    element.classList.toggle("error", isError);
    element.classList.toggle("success", !isError && Boolean(message));
}

async function fetchJson(url, options = {}) {
    const response = await fetch(url, options);
    if (!response.ok) {
        let errorMessage = `Request failed for ${url} with status ${response.status}`;

        try {
            const errorPayload = await response.json();
            if (typeof errorPayload.message === "string" && errorPayload.message.trim()) {
                errorMessage = errorPayload.message;
            } else if (typeof errorPayload.detail === "string" && errorPayload.detail.trim()) {
                errorMessage = errorPayload.detail;
            } else if (typeof errorPayload.error === "string" && errorPayload.error.trim()) {
                errorMessage = errorPayload.error;
            }
        } catch (error) {
            console.debug("Unable to parse error response", error);
        }

        throw new Error(errorMessage);
    }
    return response.json();
}
