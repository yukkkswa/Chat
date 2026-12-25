package app.nookdm.chat

/** What's New. Opens once after every update, so each versionName in app/build.gradle.kts needs an entry here. */
val CHANGELOG: List<Pair<String, List<String>>> = listOf(
    "3.0.0" to listOf(
        "Nook is now a real Android app, rebuilt from the ground up. It starts faster, scrolls smoothly and works in the background",
        "Friends text you while the app is closed, on their own schedule",
        "No friend limit. Send your own requests from Add Friend, and wait for people to answer in their own time",
        "Everyone was rewritten. They type their own way, skim, leave you on read, have quiet days, change their mind and forget things",
        "They remember plans you mention and ask how it went. Mutual friends talk about you",
        "Friends have weekly routines, so you can see when they're in class, playing something or listening to music",
        "Tell someone you love or hate the song they're playing. They have opinions",
        "Once in a while a friend adds you to a new group chat",
        "Each theme now changes the whole app: navigation, chat list, bubbles, ticks, settings and profiles, with its own sounds",
        "Nicknames, mute and block",
        "Automatic backup to Documents/Nook on your phone. It includes your API keys unless you turn that off in Data & Backup",
        "New updates install over the old app once the signing key is set up",
    ),
    "2.0.0" to listOf(
        "Friends now find you: up to two friend requests a day, sometimes through someone you both know",
        "Everyone starts as a stranger and warms up over time. They have their own country, clock, sleep, job and moods",
        "Group chats, including the odd one a friend adds you to",
        "Seven full themes: Discord, WhatsApp, Telegram, Signal, iMessage, Slack and our own, Lantern",
        "Profile effects, item rarities, free cases to open and a card you can tilt in 3D",
        "Search inside a chat, pin messages, voice notes and edited messages",
    ),
    "1.0.0" to listOf("The first release: friends with hidden personalities, GIFs, stickers, replies, reactions and a free store"),
)
