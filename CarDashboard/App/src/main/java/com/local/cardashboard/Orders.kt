package com.local.cardashboard

enum class Order(vararg val words: String) {
    // Order matters: "save" and "stop" are checked before the more general words.
    Stop("stop navigation", "stop route", "रास्ता बंद", "नेविगेशन बंद", "रास्ता रोक"), Save("save this", "save place", "सेव", "याद रख"), Pause("pause", "stop", "रोक", "बंद कर", "band kar"), Next("next", "अगला", "agla"),
    Home("go home", "take me home", "घर", "ghar"), Work("office", "go to work", "ऑफिस", "ऑफ़िस", "दफ्तर", "काम पर"),
    Fuel("petrol", "fuel", "पेट्रोल", "डीजल", "डीज़ल"), Play("play", "music", "प्ले", "गाना", "गाने", "gana", "चलाओ"),
}
/** Finds the order in a spoken sentence, in Hindi or English. */
fun readOrder(sentence: String): Order? { val spoken = sentence.lowercase(); return Order.entries.firstOrNull { order -> order.words.any { it in spoken } } }
