# Munshi

*A munshi is the person who keeps a shop's books.*

Small Indian grocery shops get their orders as chat messages: **"2 kilo aata aur doodh 2 packet, 20 rupaye ka dhaniya"**.
Someone has to read each one, work out which milk is meant, add up the prices and write it into the khata, the credit book.
Munshi prepares all of that, and the shopkeeper only checks and confirms.

```
Customer:    2 kilo aata aur doodh 2 packet, 20 rupaye ka dhaniya

Munshi:      Likh liya:
             • 2 kg Chakki Atta (loose) - ₹84
             • 200 g Fresh Coriander Leaves - ₹20
             Total: ₹104

             "doodh" mein kaunsa?
             1. Amul Taaza Toned Milk 500 ml - ₹29
             2. Amul Gold Full Cream Milk 500 ml - ₹35
             3. Mother Dairy Cow Milk 500 ml - ₹30
```

Java 21, Spring Boot 4, **Spring AI 2**, PostgreSQL. The language model runs on your own computer with Ollama, so it costs
nothing and no customer message leaves the house.

## The idea

**The model only reads. Plain code decides.** The model copies items and amounts out of the message. Java finds the product,
reads "dhai sau gram", calculates the price and writes the reply, and the shopkeeper confirms. If anything is unclear, the
customer is asked.

On 75 test messages that were kept sealed until the end:

| | Read completely right | Wrong without anybody noticing |
|---|---|---|
| Model alone | 32% | 35 of 75 |
| **Munshi** | **91%** | **3 of 75** |

The messages were written for this project, not by real customers. [docs/RESULTS.md](docs/RESULTS.md) explains what these numbers
do and do not say, including that the embedding search turned out to add nothing.

## Run it

You need Windows, Java 21 and [Ollama](https://ollama.com) with two models (about 5.3 GB together):

```
ollama pull qwen2.5:7b
ollama pull embeddinggemma
```

PostgreSQL comes along as a Java library, so there is nothing else to install. From this folder:

| Command | What it does |
|---|---|
| `scripts\build.cmd` | Compiles. With `test` behind it, it also runs the tests |
| `scripts\app.cmd` | Starts the shop |
| `scripts\evals.cmd dev` | Measures how often orders are read correctly |

- **http://localhost:8080/chat.html** is a pretend WhatsApp. You are the customer.
- **http://localhost:8080** is the shopkeeper's page. User `shop`, password `munshi-local`. This password is only for your own
  computer, where the app accepts no connections from outside. Anywhere else set `MUNSHI_PASSWORD`.

Stop it with Ctrl+C. Your orders stay in `.munshi` in your user folder; delete that folder to start from zero.

Real chats: create a bot with Telegram's BotFather and set `TELEGRAM_BOT_TOKEN`. Claude instead of the local model: set
`ANTHROPIC_API_KEY` and start with `--spring.profiles.active=local,claude`.

## Try these

1. `2 kilo aata aur doodh 2 packet`, then `2`, then confirm on the shopkeeper's page. Next time `doodh 1` asks nothing.
2. `daant wala paste aur 20 rupaye ka dhaniya`. No product has "daant" in its name.
3. `kal ka doodh kharab nikla`. A complaint goes to a person.
4. Ask for something odd, press **Fix** on the shopkeeper's page, and ask again as the customer. It has learned the phrase.
5. Stop Ollama and send an order. Nothing is lost: after about 40 seconds the shopkeeper gets it.
6. Ask the assistant `Aaj kitni bikri hui?`, then `Aur kal?`, then try to make it change something.

## What to read

| File | For |
|---|---|
| [docs/STUDY-GUIDE.md](docs/STUDY-GUIDE.md) | **Start here.** The order to read the code in, exercises, interview questions |
| [docs/DESIGN.md](docs/DESIGN.md) | How it works, what happens when something breaks, where Spring AI is used |
| [docs/RESULTS.md](docs/RESULTS.md) | The measurements, and what went wrong on the way |

## Not tested

Nobody should have to find this out alone:

- **No real shop has used it.** The catalogue is invented, and all 110 test messages were written for this project.
- **Telegram** was tested against a small stand-in server, not the real one.
- **The Claude profile** has never been run, because there was no API key.
- **Voice notes and WhatsApp** are not built.
