package app.nookdm.chat

/** What's New. Opens once after every update, so each versionName in app/build.gradle.kts needs an entry here. */
val CHANGELOG: List<Pair<String, List<String>>> = listOf(
    "3.2.0" to listOf(
        "Nook has a new icon",
        "Reply to a message or mark it as read right from the notification",
        "Banners and notifications look more like your theme, and a banner leaves when you open its chat",
        "A new switch in Notifications hides message text",
        "Developer Mode has a test call, so you can try talking out loud before real calls arrive",
    ),
    "3.1.0" to listOf(
        "Three themes, done properly: Discord, Signal and Telegram were rebuilt down to the spacing, ticks and composers. The other four are gone, and anyone who used one starts in Discord",
        "Accounts: sign up with an email and password, switch between accounts and give each one its own friends and chats. The chats you already have can move into your first account. Accounts live on this phone, not on a server",
        "Swipe to reply always glides back now, however you let go, with a small tick when it's far enough",
        "Friends no longer type forever and then time out. Slow models get a time limit, Flash-Lite steps in when needed, and thinking never ends up in a message",
        "Friends have names like real people do",
        "Friends quote older messages when they answer them. Tap the quote to jump there",
        "Now and then a friend sends a link card for a video or a song. They're made up, so there's nothing behind them",
        "Messages go from sent to delivered to read at their own pace, slower when someone's phone is dying or they're asleep",
        "Group chats show who is typing, also when several people are",
        "A line marks what's new since you last looked, and a button takes you back to the bottom",
        "Statuses change through the day, and people who left you on read sometimes say why",
        "Friends fix their typos in place, with a quieter edited mark",
    ),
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
