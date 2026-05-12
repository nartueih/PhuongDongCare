# Rasa Bot (Free PoC)

This folder contains a minimal Rasa bot for testing with the web chatbot UI in PhuongDongCare.

## 1) Install Rasa (Python 3.10 recommended)

```bash
pip install rasa
```

## 2) Train model

```bash
cd rasa-bot
python -m rasa train

```

## 3) Run Rasa API for the web app

```bash
rasa run --enable-api --cors "*" --port 5005
ollama serve
```

Quick check REST webhook:

```bash
curl -X POST http://localhost:5005/webhooks/rest/webhook \
  -H "Content-Type: application/json" \
  -d "{\"sender\":\"test\",\"message\":\"xin chao\"}"
```

## 4) Start Spring Boot app

The backend proxy endpoint is:

`POST /api/chat`

It forwards to:

`chatbot.rasa.url=http://localhost:5005/webhooks/rest/webhook`

Configured in:

`src/main/resources/application.properties`

## 5) Test from homepage

Open homepage and click the floating chat icon at bottom-right.
