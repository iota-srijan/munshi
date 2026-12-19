# Eval results, dev messages

35 messages.

| System | Right | Safe miss | Silent mistake | Intent right | Median time | Slowest |
|---|---|---|---|---|---|---|
| 1 model alone | 13 of 35 (37%) | 5 | 17 | 30 of 35 | 2.7 s | 5.7 s |
| 2 basic RAG | 18 of 35 (51%) | 7 | 10 | 35 of 35 | 1.0 s | 2.2 s |
| 3 meaning + chooser | 27 of 35 (77%) | 8 | 0 | 35 of 35 | 1.7 s | 4.0 s |
| 4 words + chooser | 34 of 35 (97%) | 1 | 0 | 35 of 35 | 1.0 s | 2.7 s |
| 5 munshi | 34 of 35 (97%) | 1 | 0 | 35 of 35 | 1.0 s | 2.8 s |

## Everything that was not right

### 1 model alone

- **SILENT_MISTAKE** `bhaiya 2 kilo aata aur 1 kilo cheeni bhej do`<br>wanted ORDER [ITEM ATTA-LOOSE 2000, ITEM SUGAR-LOOSE 1000]<br>got ORDER [ITEM ATTA-AASHIRVAAD-5 2000, ITEM SUGAR-LOOSE 1000]
- **SILENT_MISTAKE** `aadha kilo tamatar, pav bhar adrak aur 2 kilo aloo`<br>wanted ORDER [ITEM TOMATO-LOOSE 500, ITEM GINGER-LOOSE 250, ITEM POTATO-LOOSE 2000]<br>got ORDER [ITEM TOMATO-LOOSE 500, NONE  0, ITEM POTATO-LOOSE 1000]
- **SILENT_MISTAKE** `doodh 2 packet`<br>wanted ORDER [WHICH MILK-MD-COW-500, MILK-AMUL-GOLD-500, MILK-AMUL-TAAZA-500 0]<br>got ORDER [ITEM MILK-AMUL-TAAZA-500 2]
- **SILENT_MISTAKE** `doodh 2 packet`<br>wanted ORDER [ITEM MILK-AMUL-GOLD-500 1000]<br>got ORDER [ITEM MILK-AMUL-GOLD-500 2]
- **SILENT_MISTAKE** `amul taaza 3 packet aur 1 bread`<br>wanted ORDER [ITEM MILK-AMUL-TAAZA-500 1500, ITEM BREAD-WHITE-400 400]<br>got ORDER [ITEM MILK-AMUL-TAAZA-500 3, ITEM BREAD-WHITE-400 1]
- **SILENT_MISTAKE** `5 maggi 2 coke`<br>wanted ORDER [ITEM MAGGI-70 350, ITEM COKE-750 1500]<br>got ORDER [ITEM MAGGI-70 70, ITEM COKE-750 750]
- **SAFE_MISS** `20 rupaye ka hara dhaniya`<br>wanted ORDER [ITEM CORIANDER-GREEN 200]<br>got PRICE [PRICE CORIANDER-GREEN-100 0]
- **SILENT_MISTAKE** `ek darjan kele aur 6 ande`<br>wanted ORDER [ITEM BANANA 12, ITEM EGG 6]<br>got ORDER [ITEM BANANA 100, ITEM EGG 6]
- **SILENT_MISTAKE** `arhar dal dedh kilo`<br>wanted ORDER [ITEM DAL-ARHAR 1500]<br>got ORDER [ITEM DAL-ARHAR 1000]
- **SAFE_MISS** `dal 1 kilo`<br>wanted ORDER [WHICH DAL-MOONG, DAL-ARHAR 0]<br>got ORDER [NONE  0]
- **SILENT_MISTAKE** `दो किलो आटा और एक किलो चीनी`<br>wanted ORDER [ITEM ATTA-LOOSE 2000, ITEM SUGAR-LOOSE 1000]<br>got ORDER [ITEM ATTA-AASHIRVAAD-5 2000, ITEM SUGAR-LOOSE 1000]
- **SILENT_MISTAKE** `nandini doodh 1 packet`<br>wanted ORDER [NONE  0]<br>got ORDER [ITEM MILK-AMUL-TAAZA-500 500]
- **SAFE_MISS** `kapde dhone ka powder surf excel 1`<br>wanted ORDER [ITEM SURF-EXCEL-1 1000]<br>got PRICE [PRICE SURF-EXCEL-1 0]
- **SILENT_MISTAKE** `daant wala paste 1`<br>wanted ORDER [ITEM TOOTHPASTE-COLGATE-100 100]<br>got ORDER [ITEM TOOTHPASTE-COLGATE-100 1]
- **SAFE_MISS** `machhar bhagane wali dawai`<br>wanted ORDER [ITEM MOSQUITO-REFILL 45]<br>got ORDER [MUCH MOSQUITO-REFILL 0]
- **SILENT_MISTAKE** `send 1 kg sugar and 2 packets of tata salt please`<br>wanted ORDER [ITEM SUGAR-LOOSE 1000, ITEM SALT-TATA-1 2000]<br>got ORDER [ITEM SUGAR-LOOSE 1000, ITEM SALT-TATA-1 1000]
- **SILENT_MISTAKE** `doodh hata do`<br>wanted ORDER [REMOVE MILK-AMUL-TAAZA-500 0]<br>got CANCEL []
- **SILENT_MISTAKE** `aata 2 nahi 5 kilo kar do`<br>wanted ORDER [CHANGE ATTA-LOOSE 5000]<br>got ORDER [ITEM ATTA-AASHIRVAAD-5 2]
- **SILENT_MISTAKE** `sarso ka tel 1 litre aur ghee aadha kilo`<br>wanted ORDER [ITEM OIL-MUSTARD-1 1000, ITEM GHEE-AMUL-500 500]<br>got ORDER [ITEM OIL-SUN-1 1000, ITEM GHEE-AMUL-500 500]
- **SILENT_MISTAKE** `colgate, 2 lux, ek vim bar`<br>wanted ORDER [ITEM TOOTHPASTE-COLGATE-100 100, ITEM SOAP-LUX-100 200, ITEM VIM-BAR-200 200]<br>got ORDER [ITEM TOOTHPASTE-COLGATE-100 100, ITEM SOAP-LUX-100 100, ITEM VIM-BAR-200 200]
- **SAFE_MISS** `basmati chawal hai kya aapke paas`<br>wanted PRICE [PRICE RICE-BASMATI 0]<br>got OTHER []
- **SILENT_MISTAKE** `kal ka dahi khatta tha, aise nahi chalega`<br>wanted OTHER []<br>got PRICE [PRICE CURD-AMUL-400 0]

### 2 basic RAG

- **SILENT_MISTAKE** `bhaiya 2 kilo aata aur 1 kilo cheeni bhej do`<br>wanted ORDER [ITEM ATTA-LOOSE 2000, ITEM SUGAR-LOOSE 1000]<br>got ORDER [MUCH ATTA-AASHIRVAAD-5 0, ITEM CHILLI-GREEN 1000]
- **SILENT_MISTAKE** `aadha kilo tamatar, pav bhar adrak aur 2 kilo aloo`<br>wanted ORDER [ITEM TOMATO-LOOSE 500, ITEM GINGER-LOOSE 250, ITEM POTATO-LOOSE 2000]<br>got ORDER [MUCH SALT-TATA-1 0, ITEM DAL-URAD 250, ITEM POTATO-LOOSE 2000]
- **SAFE_MISS** `doodh 2 packet`<br>wanted ORDER [WHICH MILK-MD-COW-500, MILK-AMUL-GOLD-500, MILK-AMUL-TAAZA-500 0]<br>got ORDER [MUCH DAL-ARHAR 0]
- **SAFE_MISS** `doodh 2 packet`<br>wanted ORDER [ITEM MILK-AMUL-GOLD-500 1000]<br>got ORDER [MUCH DAL-ARHAR 0]
- **SILENT_MISTAKE** `amul taaza 3 packet aur 1 bread`<br>wanted ORDER [ITEM MILK-AMUL-TAAZA-500 1500, ITEM BREAD-WHITE-400 400]<br>got ORDER [ITEM MILK-AMUL-TAAZA-500 1500, ITEM BREAD-BROWN-400 400]
- **SAFE_MISS** `20 rupaye ka hara dhaniya`<br>wanted ORDER [ITEM CORIANDER-GREEN 200]<br>got ORDER [MUCH OIL-GROUNDNUT-1 0]
- **SAFE_MISS** `ek darjan kele aur 6 ande`<br>wanted ORDER [ITEM BANANA 12, ITEM EGG 6]<br>got ORDER [MUCH CHANA-KALA 0, ITEM EGG 6]
- **SILENT_MISTAKE** `dal 1 kilo`<br>wanted ORDER [WHICH DAL-MOONG, DAL-ARHAR 0]<br>got ORDER [ITEM DAL-CHANA 1000]
- **SAFE_MISS** `pyaaz bhej dena`<br>wanted ORDER [MUCH ONION-LOOSE 0]<br>got ORDER [MUCH POHA-LOOSE 0]
- **SILENT_MISTAKE** `दो किलो आटा और एक किलो चीनी`<br>wanted ORDER [ITEM ATTA-LOOSE 2000, ITEM SUGAR-LOOSE 1000]<br>got ORDER [MUCH ATTA-AASHIRVAAD-5 0, ITEM CHILLI-GREEN 1000]
- **SILENT_MISTAKE** `nandini doodh 1 packet`<br>wanted ORDER [NONE  0]<br>got ORDER [ITEM NAMKEEN-MIX-200 200]
- **SAFE_MISS** `pyaz 1kg tamater 500g hari mirch 100g`<br>wanted ORDER [ITEM ONION-LOOSE 1000, ITEM TOMATO-LOOSE 500, ITEM CHILLI-GREEN 100]<br>got ORDER [MUCH BATTERY-AA 0, MUCH EGG 0, MUCH NAMKEEN-MIX-200 0]
- **SILENT_MISTAKE** `daant wala paste 1`<br>wanted ORDER [ITEM TOOTHPASTE-COLGATE-100 100]<br>got ORDER [ITEM OIL-GROUNDNUT-1 1000]
- **SAFE_MISS** `machhar bhagane wali dawai`<br>wanted ORDER [ITEM MOSQUITO-REFILL 45]<br>got ORDER [MUCH DAL-MASOOR 0]
- **SILENT_MISTAKE** `doodh hata do`<br>wanted ORDER [REMOVE MILK-AMUL-TAAZA-500 0]<br>got ORDER [REMOVE DAL-ARHAR 0]
- **SILENT_MISTAKE** `aata 2 nahi 5 kilo kar do`<br>wanted ORDER [CHANGE ATTA-LOOSE 5000]<br>got ORDER [ITEM ATTA-AASHIRVAAD-5 5000]
- **SILENT_MISTAKE** `sarso ka tel 1 litre aur ghee aadha kilo`<br>wanted ORDER [ITEM OIL-MUSTARD-1 1000, ITEM GHEE-AMUL-500 500]<br>got ORDER [ITEM TOMATO-LOOSE 1000, ITEM GHEE-AMUL-500 500]

### 3 meaning + chooser

- **SAFE_MISS** `bhaiya 2 kilo aata aur 1 kilo cheeni bhej do`<br>wanted ORDER [ITEM ATTA-LOOSE 2000, ITEM SUGAR-LOOSE 1000]<br>got ORDER [WHICH ATTA-LOOSE, ATTA-AASHIRVAAD-5 0, ITEM SUGAR-LOOSE 1000]
- **SAFE_MISS** `aadha kilo tamatar, pav bhar adrak aur 2 kilo aloo`<br>wanted ORDER [ITEM TOMATO-LOOSE 500, ITEM GINGER-LOOSE 250, ITEM POTATO-LOOSE 2000]<br>got ORDER [ITEM TOMATO-LOOSE 500, ITEM GINGER-LOOSE 250, WHICH POTATO-LOOSE, NAMKEEN-BHUJIA-200 0]
- **SAFE_MISS** `doodh 2 packet`<br>wanted ORDER [WHICH MILK-MD-COW-500, MILK-AMUL-GOLD-500, MILK-AMUL-TAAZA-500 0]<br>got ORDER [WHICH MILK-MD-COW-500, MILK-AMUL-GOLD-500 0]
- **SAFE_MISS** `amul taaza 3 packet aur 1 bread`<br>wanted ORDER [ITEM MILK-AMUL-TAAZA-500 1500, ITEM BREAD-WHITE-400 400]<br>got ORDER [ITEM MILK-AMUL-TAAZA-500 1500, WHICH BREAD-WHITE-400, BREAD-BROWN-400 0]
- **SAFE_MISS** `ek darjan kele aur 6 ande`<br>wanted ORDER [ITEM BANANA 12, ITEM EGG 6]<br>got ORDER [WHICH DAL-MOONG, BANANA 0, ITEM EGG 6]
- **SAFE_MISS** `nandini doodh 1 packet`<br>wanted ORDER [NONE  0]<br>got ORDER [WHICH MILK-MD-COW-500, MILK-AMUL-GOLD-500 0]
- **SAFE_MISS** `pyaz 1kg tamater 500g hari mirch 100g`<br>wanted ORDER [ITEM ONION-LOOSE 1000, ITEM TOMATO-LOOSE 500, ITEM CHILLI-GREEN 100]<br>got ORDER [ITEM ONION-LOOSE 1000, WHICH TOMATO-LOOSE, KETCHUP-500 0, ITEM CHILLI-GREEN 100]
- **SAFE_MISS** `doodh hata do`<br>wanted ORDER [REMOVE MILK-AMUL-TAAZA-500 0]<br>got ORDER [WHICH MILK-MD-COW-500, MILK-AMUL-GOLD-500 0]

### 4 words + chooser

- **SAFE_MISS** `nandini doodh 1 packet`<br>wanted ORDER [NONE  0]<br>got ORDER [WHICH MILK-AMUL-TAAZA-500, MILK-AMUL-GOLD-500 0]

### 5 munshi

- **SAFE_MISS** `nandini doodh 1 packet`<br>wanted ORDER [NONE  0]<br>got ORDER [WHICH MILK-AMUL-TAAZA-500, MILK-MD-COW-500, MILK-AMUL-GOLD-500 0]
