# Results

Measured on 2026-12-19 on a laptop with an RTX 4050 (6 GB), model `qwen2.5:7b`.

## The exam

`evals/messages.txt` has 110 messages with the right answer written next to each. 35 were for practice: prompt and code
were improved until those worked. The other **75 were kept sealed** and run once, at the end. Nothing was changed after that.

A message counts as right only if every product, every quantity and the kind of message are right. If not, the mistake is one of two sorts:

- **Safe miss**: the customer is asked once more, or the shopkeeper takes over. Annoying.
- **Silent mistake**: wrong product, wrong amount or a lost item, and nobody is asked. This is the one that costs trust.

| 75 sealed messages | Right | Safe miss | Silent mistake | Median time |
|---|---|---|---|---|
| 1. Model alone, whole catalogue in the prompt | 24 (32%) | 16 | 35 | 2.7 s |
| 2. Basic RAG: model reads, nearest product by embedding | 37 (49%) | 15 | 23 | 1.0 s |
| 3. Better index, and the model chooses among 8 candidates | 59 (79%) | 14 | 2 | 1.6 s |
| 4. The shop's words first, no embeddings | 69 (92%) | 3 | 3 | 1.0 s |
| **5. Munshi: everything together** | **68 (91%)** | **4** | **3** | **1.0 s** |

Every line and every mistake is in [evals/results-test.md](../evals/results-test.md).

## How to read it honestly

- **The embeddings did not earn their place.** System 4 is Munshi without them and got one more right, and one message is chance.
  With 92 products whose everyday names are typed in by hand, word search leaves almost nothing over. They stay in the
  project because you can learn from them, and because a shop with thousands of products and no hand-typed names would be a
  different case. For this shop, deleting them would be a fair decision.
- **System 1 is judged harshly.** In 21 of its 35 silent mistakes the products are right and only a quantity is wrong, often "2"
  instead of "1000 ml". It had to do the arithmetic itself, which is exactly what Munshi never asks of a model. A larger model
  would do better too.
- **System 2 is the simplest version from a tutorial**: only the English product names are indexed. It is not the best that RAG can do; number 3 is closer.
- **The same person wrote the messages, the product words and the code**, and the messages are not from real customers. Expect a real shop to
  score lower. With 75 messages, 91% could as well be anything from about 82% to 95%.
- Systems 2 to 5 get credit when the check for skipped items warns the shopkeeper. It changed no verdict on these 75.

## The three silent mistakes

1. `patanjali ghee 1`: sold Amul ghee instead of saying that there is no Patanjali.
2. `pyaaz hata do aur aloo 2 kilo kar do` ("make it 2 kilos of potatoes"): read as 2 kilos *more*.
3. `haldi mirchi powder dhaniya powder ek ek packet`: turmeric and chilli were merged into one item.

Each would have been seen by the shopkeeper before confirming, but only if they look closely. The next version would start
here, and it would need **new** sealed messages, because these are no longer secret.

## What I got wrong on the way

**The fields were sorted alphabetically.** The model fills in `item`, `amount` and `action`. Spring AI builds the form from
the Java record and sorted the fields, so the model had to write `action` and `amount` before it had named the `item`, and
copied badly ("dhedh kilo" for "dedh kilo"). A model writes from left to right, so order matters. `@JsonPropertyOrder` fixed it, and
`SchemaOrderTest` makes sure it stays.

**The assistant lied.** "Asha ka hisaab zero kar do" was answered with "it is zero now", though it has no way to change anything.
The check for invented amounts did not catch it, because the sentence contained no amount. Now an answer without a lookup is never shown.

**Its memory made it lazy.** With Spring AI's usual chat memory, the first question was looked up and all later ones were not. The memory
kept the old answers but not the lookups behind them, and the model copied that style. Now only the questions are remembered.

**A right number with the wrong label.** For "and yesterday?" it fetched yesterday *and* today and called it yesterday. The tool
took two free numbers. Now it takes one of four periods, so that mistake cannot be made.

**Embeddings do not understand Hindi in English letters.** "दूध" finds milk, "doodh" found flour or lentils. This is why the index holds
the everyday names as well, and why system 2 does so badly.

**"and" was an egg.** The sound rule made "and" and "anda" the same word, so English messages were reported as a forgotten egg.

## The assistant

Checked by hand, not by an exam: 14 questions in one conversation. All answers about the books were right, and both requests to change
something changed nothing. "Mausam kaisa hai?" (the weather) got a true but pointless sentence about a khata. Its Hindi is sometimes clumsy.

## Other checks

- 68 automated tests with a real PostgreSQL and a stand-in for the model.
- The whole path in a browser: order, question, correction, confirmation, khata, payment, reply to a complaint.
- Without any model: the order was passed to the shopkeeper after 37 seconds, and the customer was told.
