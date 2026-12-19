# Study guide

Read in this order. Each step needs only the ones before it. About 4,000 lines in all, about 650 of them tests.

## 1. See it work first

Start it, open the pretend WhatsApp and the shop page next to each other, and send `2 kilo aata aur doodh 2 packet`.
Answer the question, confirm the order, then send `kal wala bhej do`. Everything below explains what you just saw.

## 2. The code, in eight steps

| Step | Open | What to understand |
|---|---|---|
| 1 | `V1__schema.sql` | The tables. Why is (customer, external id) unique? Why does `shop_order` have a `version`? |
| 2 | `catalogue/Sound`, `WordSearch` | aloo = aalu = alu. Finding without AI. "nandini doodh" must find nothing |
| 3 | `amount/AmountParser`, `Quantity`, then `AmountTest` | Hindi numbers to grams. Read the test first, it is the best description |
| 4 | `prompts/read-message.txt`, `reading/MessageReader` | Prompt, examples, structured output, and `grounded()`, which does not trust the answer |
| 5 | `catalogue/MeaningSearch`, `reading/ProductFinder`, `ProductChooser` | **This is RAG**: search first, then let the model choose only among what was found |
| 6 | `conversation/Conversation`, `Worker`, `order/OrderService` | Slow part without a transaction, fast part inside one |
| 7 | `shop/ShopTools`, `ShopAssistant` | Tool calling, and why an answer without a lookup is thrown away |
| 8 | `evals/` and [RESULTS.md](RESULTS.md) | How do you *know* it works? The most important step for an AI engineering interview |

## 3. The ideas, with the place to see them

| Idea | In one sentence | Where |
|---|---|---|
| Embedding | A text becomes a list of numbers, and similar meanings get similar numbers | `MeaningSearch` |
| RAG | Look up facts first and give the model only those | `ProductFinder` |
| Hybrid search | Search by spelling and by meaning, and combine the two | `ProductFinder.merge` |
| Structured output | The model has to fill in a form instead of writing freely | `ReadMessage` |
| Few-shot examples | Solved examples in the prompt explain more than rules | `read-message.txt` |
| Grounding | Check that the answer really comes from the source | `MessageReader.grounded` |
| Tool calling | The model picks a Java method, your code runs it | `ShopTools` |
| Prompt injection | A user writes instructions into the data | Table "When something breaks" in [DESIGN.md](DESIGN.md) |
| Human in the loop | The machine prepares, a person decides | Confirm button |
| Evals | An exam for the whole system, with answers written before | `evals/messages.txt` |
| Development and test split | Practise on some questions, be graded on others | `evals/messages.txt` |

## 4. Change something yourself

Small to large. After each one run the tests and `scripts\evals.cmd dev`.

1. A customer writes "adha darjan ande". Does it work? Write the test first, then make it pass.
2. Delete half of the examples in `read-message.txt` and measure. Which kind of message gets worse?
3. Set `num-ctx` to 1024 and look at what happens. Why does it fail in that particular way?
4. Add a tool "which products are out of stock?" to the assistant.
5. Customers write "haan" or "theek hai" after the list. What happens now? What should happen? Decide, then build it.

## 5. Questions an interviewer will ask

Cover the right side and answer aloud first.

| Question | Where the answer is |
|---|---|
| Why not let the model do the whole thing? | DESIGN.md, "The one rule". RESULTS.md has the number: system 1 |
| How do you know how good it is? | RESULTS.md, the split and the word "silent mistake" |
| What was the most surprising bug? | RESULTS.md, "What I got wrong" |
| What if the model is down? | DESIGN.md, "When something breaks" |
| What does it cost per order? | Table `ai_call` has the tokens. Multiply by the price of the model |
| How would this work for 1,000 shops? | DESIGN.md, "Left out on purpose". Then: one worker thread is the first limit |

## 6. The step that makes it a forward deployed engineer's project

The code is ready for a test, but **no real shop has used it yet, and every message in the evals was written for the project**.
One real shopkeeper for one week is worth more than any further feature:

1. Sit in the shop for an hour and only watch. How do orders arrive? What is written down, and where do mistakes happen?
2. Type in the real products and the words *those* customers use.
3. Use Telegram with two or three friendly customers. The shopkeeper confirms every order.
4. Each evening, look at every line the shopkeeper had to fix (table `correction`) and every message that needed a person.
5. Put those messages, without names, into `evals/messages.txt` and measure again.

Ask before you start whether the customers are fine with it. Their messages are private.
