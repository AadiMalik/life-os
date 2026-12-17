# On-device AI (optional)

Life OS answers its known commands ("next medicine", "bills this month", "last sugar", …)
with its own rules on every phone. This is **lite mode** and needs nothing extra.

Phones with about **6 GB of RAM or more** and a 64-bit processor can also answer free-form
questions ("When did Ammi last see the doctor and what is due this week?") with a small
language model that runs **on the phone** (MediaPipe LLM Inference). The model only gets a
list of facts from the user's own saved data, is told to answer from them alone, and never to
give medical advice; questions asking for a medicine decision get a fixed "ask your doctor"
reply without going to the model.

## Adding a model

1. On a computer or the phone, download an instruction model in MediaPipe `.task` format,
   for example **Gemma 3 1B instruct, int4** (about 550 MB) from Kaggle (Google's Gemma
   models) or the `litert-community` pages on Hugging Face. Accept the model's licence there.
2. Put the file on the phone (Downloads is fine).
3. Life OS → Settings → On-device AI → **Choose model file**. It is copied into the app's
   private storage; you can then delete the download.
4. Ask the assistant anything it does not already know. Answers are marked
   "On-device AI … can be wrong".

Remove it any time with **Remove model** (frees the space).

Nothing is sent anywhere: the model, the question and the answer stay on the phone.
