(function () {
    const launcher = document.getElementById("chatbot-launcher");
    const panel = document.getElementById("chatbot-panel");
    const form = document.getElementById("chatbot-form");
    const input = document.getElementById("chatbot-input");
    const messages = document.getElementById("chatbot-messages");
    const suggestions = document.getElementById("chatbot-suggestions");

    if (!launcher || !panel || !form || !input || !messages || !suggestions) {
        return;
    }

    const senderId = "web-user-" + Math.random().toString(36).slice(2, 10);

    function addMessage(text, type) {
        const msg = document.createElement("div");
        msg.className = "chatbot-message " + type;
        msg.textContent = text;
        messages.appendChild(msg);
        messages.scrollTop = messages.scrollHeight;
    }

    function renderSuggestions() {
        suggestions.innerHTML = "";
        const quickActions = [
            { label: "Đăng ký bệnh nhân", value: "hướng dẫn đăng ký bệnh nhân" },
            { label: "Đăng ký bác sĩ", value: "hướng dẫn đăng ký bác sĩ" },
            { label: "Đăng nhập", value: "hướng dẫn đăng nhập" },
            { label: "Đặt lịch khám", value: "hướng dẫn đặt lịch khám" },
            { label: "Số hotline", value: "số hotline là gì" }
        ];

        quickActions.forEach(function (action) {
            const button = document.createElement("button");
            button.type = "button";
            button.className = "chatbot-chip";
            button.textContent = action.label;
            button.addEventListener("click", function () {
                sendMessage(action.value);
            });
            suggestions.appendChild(button);
        });
    }

    async function sendMessage(text) {
        addMessage(text, "user");

        try {
            const response = await fetch("/api/chat", {
                method: "POST",
                headers: { "Content-Type": "application/json" },
                body: JSON.stringify({
                    sender: senderId,
                    message: text
                })
            });

            if (!response.ok) {
                throw new Error("HTTP " + response.status);
            }

            const data = await response.json();
            const replies = Array.isArray(data.replies) ? data.replies : [];

            if (replies.length === 0) {
                addMessage("Xin lỗi, hiện tại tôi chưa có câu trả lời phù hợp.", "bot");
                return;
            }

            replies.forEach(function (reply) {
                addMessage(reply, "bot");
            });
        } catch (error) {
            addMessage("Không thể kết nối chatbot. Vui lòng thử lại sau.", "bot");
        }
    }

    launcher.addEventListener("click", function () {
        panel.classList.toggle("open");
        if (panel.classList.contains("open") && messages.childElementCount === 0) {
            addMessage("Xin chào, tôi có thể hướng dẫn bạn đăng ký, đăng nhập và đặt lịch khám.", "bot");
            renderSuggestions();
        }
    });

    form.addEventListener("submit", function (event) {
        event.preventDefault();
        const text = input.value.trim();
        if (!text) {
            return;
        }
        input.value = "";
        sendMessage(text);
    });
})();
