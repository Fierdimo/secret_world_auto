# Secret World Auto: what has changed, and why

9 December 2026

My last update, on 17 November, explained how Secret World would sit next to
the car's navigation instead of competing with it. At that point the app was a
proof of concept. It had just dropped Mapbox, and it had only been seen inside
an emulator that could neither speak nor listen.

Three weeks later, Secret World runs on Pleos's official emulator with Pleos's
own libraries. It hands routes to the car's navigation and tells the trip as a
story. It understands far more of what a driver says, keeps working without
coverage, and follows Pleos's rules for use while driving.

This document comes with three short videos recorded this week. It covers:
1. what was built;
2. what the videos show, and what they cannot show yet;
3. the decisions that came out of the work, two of them in some detail:
   - why Secret World carries its own AI model;
   - why, for now, the driver can choose a navigation app other than Pleos's;
4. a proposal: to launch first on Android Auto. There we can test in real cars
   instead of an emulator, and start earning from the work already done
   without waiting for Pleos.

## Part 1 · What Secret World does now

### It runs on Pleos, with Pleos's own pieces

In November the hand-over to the navigation went through a connection I had
built by hand, because Pleos had not published its library yet. Pleos has
since published it, **NaviHelper**, together with its voice and listening
libraries, and Secret World now uses all three. I also replaced the parts I
had built by reading Pleos's internal code. Pleos's licence does not allow
that, and they could have blocked the app at review.

On the official emulator, the whole flow works:
1. Secret World sends the destination.
2. Pleos's navigation calculates the route and starts guiding.
3. Secret World follows what happens: route started, cancelled, arrived.
4. When the navigation reports arriving, Secret World treats it as reaching
   that stop of the itinerary.
5. If the navigation cannot find a route, Secret World says so instead of
   staying silent.

Secret World reads the car's speed and gear through standard Android
Automotive. Pleos's vehicle library for third-party apps does not provide
them.

### A trip told as a story

An itinerary used to be a list of stops. It is now told the way a guide would
tell it:

- **At the start**, one sentence with the shape of the day: how many stops,
  from where to where, and how long it takes.
- **On the way to each stop**, what is worth noticing in between: at most two
  names, so the driver is not overloaded.
- **When passing something with a story**, a short cue such as "on your left,
  the Arch of Constantine, …", followed by a question. The full story is only
  told if the driver says yes.
  - These cues never interrupt something else.
  - They don't come up when the car is stopped, or for places behind it or far
    from the road.
  - There is at most one every 45 seconds.
  - They can be switched off in Settings.
- **At the end**, what the day gave: places visited, stories heard, time
  spent.

The list of nearby places also follows the car now. Before, it could stay
stuck on the Colosseum after the car had moved on.

### It understands much more of what drivers say

The voice commands now understand about **260 everyday ways of asking for
each thing**, in English, Spanish and Italian. 103 of them were not
understood before. They include:
- "where can I park", "sono in riserva", "quiero ir ahí";
- famous places named in any of the three languages: "llévame al coliseo",
  "portami al Colosseo" and "take me to the Colosseum" all reach the same
  place.

Two problems that a demo would have exposed are fixed:
- **Changes of mind.** "Forget the museums, take me to the Colosseum" no
  longer goes to the museums.
- **Lost answers.** After Secret World asked a follow-up question, the next
  answer was sometimes lost. That no longer happens.

On top of this there is an optional AI model that understands what fixed
rules cannot. It is explained in Part 3, because it is the decision with the
most consequences.

### It keeps working without coverage

Cars lose signal, and a guide that goes silent in a valley is not a guide.
- **Around the car.** The first time the car passes through an area with
  coverage, Secret World quietly saves what it needs there: places, photos,
  the most common searches and the map. An area is about 5 km across.
- **Along an itinerary.** When an itinerary starts, it saves the areas of every
  stop and of the road between them, up to about 55 km.

On the emulator, an 18 km trip needed 5 areas, and the 4 new ones were saved
in 38 seconds.

### It is safe to use while driving

Pleos publishes a design guide for apps used while driving, and Secret World
now follows it. When the car moves:
- animations stop;
- nothing can be edited or typed;
- lists are cut to three items;
- the driver's words are not shown on screen.

I also measured the screens against the guide's numbers:
- text contrast;
- text size, line count and paragraph length;
- touch targets, using the 76 dp Android Automotive minimum.

The light theme's amber did not reach the required contrast and was darkened.
The rest passed.

### It works by touch alone, too

Not every car will let Secret World speak and listen. When it can't, it detects
this on start-up and switches to touch without blocking anything. The
itinerary's questions ("how much time do you have?", "what do you like?")
and its proposal appear as cards over the map, with every answer as a button.

### Places look better, and are credited

The page of a place was redesigned:
- a large photo at the top, with the name, "Listen" and "Take me there"
  always in view;
- below it, the story with "See more", and a small map of the spot.

Duplicate stops that came from Wikipedia articles with the same title are
gone.

Publishing requires crediting other people's content, and Secret World now
does:
- **On each place:** whether the text comes from Wikipedia, and the author and
  licence of each photo.
- **In Settings:** the full list of maps, data and models it uses.

## Part 2 · What the videos show, and what they cannot show yet

All three videos were recorded on Pleos's official emulator: a program that
imitates the car's screen and system on a computer. Today it is the only way
to run a Pleos app, because we have neither a car nor a development unit.
- **It is faithful** for the screens and for what the app decides to do.
- **It has limits:** it has no real microphone, its car does not drive down a
  road, and it runs on a computer, not on the car's hardware.

### What you see

**1 · Talking to it (83 seconds).** In one conversation, the driver:
- asks about the Colosseum in Spanish;
- stops the story in Italian;
- changes their mind in English: "forget the coffee, what's around here";
- picks "the third one" from the list on screen;
- says "stop".

Each order is understood in under a second. Watch for three things:
- three languages in the same conversation;
- the change of mind, which goes to "what's around here" and not to coffee;
- "the third one", which only makes sense because the app knows what it has
  just listed.

The pause of a few seconds between phrases comes from the emulator, not from
the app. The emulator cannot hear, so each phrase is fed in as text and waits
for the next listening turn.

**2 · Handing the route to the navigation (76 seconds).** "Take me there" on the
Colosseum opens the route to the Trevi Fountain in Organic Maps: 5.9 km,
11 minutes. It uses Organic Maps because Pleos's own navigation only
calculates routes in South Korea (see Part 3).

**3 · Driving through Rome (2 and a half minutes).** The car drives from the
Imperial Fora past the Colosseum and down to the Circus Maximus. For this
video I made the emulator's car follow those streets point by point. Watch
for three things:
- **The places around change as the car moves.** The list goes from the
  Imperial Fora to the Palatine and then the Circus Maximus. While driving it
  shows only three places, nothing can be typed and nothing moves on screen.
- **It tells you what you are passing.** "Just ahead: the Basilica of Saints
  Cosmas and Damian… Want to hear more?" The driver says "yes" and hears the
  story while driving, then "stop". It keeps announcing places on the way,
  never more than one every 45 seconds, and the driver says "no, thanks" to
  the others.
- **It parks.** When the car stops, the full screen comes back.

In a real car, the navigation app is usually in front during a trip. Secret
World keeps working behind it:
- the announcements and the stories are spoken, so the driver hears them
  without looking at Secret World;
- the list of places is seen when the driver splits the screen or switches
  to Secret World.

### What the videos cannot show yet

Some of the most important work does not show on an emulator:

- **The rest of the trip.** The emulator's car can follow a street, but not a
  whole trip with stops. Arriving at a stop, and the story of each leg, still
  have to be seen in a real car.
- **Working without coverage.** It works, and I measured it: an 18 km trip
  saved in 38 seconds. But it happens quietly by design, so there is nothing
  to see on screen.
- **Real speed on the car.** We don't know the car's hardware yet. On the
  emulator, the AI model takes about a minute to be ready after the app opens.
  Until then, the fixed rules answer on their own.
- **A real microphone, with road noise.**
- **Pleos's own navigation outside Korea.** It does not exist yet (see Part 3).

### Small problems still open

They are being fixed while the tests finish. None of them gets in the way of a
demo:
- **Places that aren't in the list.** A famous place that is not in the list
  around the car is not found yet. For example, "tell me about the Circus
  Maximus" fails when it is not nearby.
- **A few catalogue entries with the wrong title.** One is called just "Rome",
  and another "Rome| The oldest Bridge in the world". Secret World no longer
  offers them as stops, but they should be renamed in the catalogue.

## Part 3 · The decisions, and why

### Why Secret World needs its own AI model

When I started on Pleos, I expected to use the AI model that Pleos offered to
apps. On the official emulator it is gone: the service answers that the
on-device model is disabled, and Pleos has withdrawn it for third-party apps.

What Pleos offers instead is **Gleo Interface**:
- an app declares up to three functions;
- Gleo, the car's assistant, may decide to call one of them;
- it works only in English.

This is useful as a way in: "Hey Gleo, plan a tour with Secret World". It is not
a way to hold a conversation inside the app. Gleo does not know what Secret
World is narrating or has just listed, and three English functions cannot
carry what drivers actually say. A few examples from the sentences I test
with:

- "the third one" and "tell me about this stop" only make sense knowing
  what was just listed or what is playing;
- "no me cuentes más de la fuente, llévame al castillo" and "non fermarti,
  continua" contain a negation, so reading them word by word gets the meaning
  backwards.

The fixed rules (the grammar) handle most orders, instantly. But the sentences
they get wrong are exactly the most natural ones, and without a model the app
could not go that deep into the vocabulary.

So the two work together:
1. **The grammar answers first**, in about 25 ms, with no connection and no
   download.
2. **The model is only asked when needed**: when the grammar does not
   understand, or when a negation or a change of mind could flip the meaning.
3. **The model only chooses what to do.** What Secret World says aloud is
   always our own written text, so the model cannot invent facts or answer in
   the wrong language.
4. **If the model takes more than 7 seconds, the grammar's reading is used.**
   7 seconds is the limit that Pleos's own assistant uses.

The model is **Gemma 4 E2B**, by Google, under the Apache 2.0 licence. It runs
on the car itself, so nothing is sent to a server to understand what the driver
said.

I tested this on the official emulator with 38 sentences. 14 of them were
deliberately tricky, with negations and changes of mind:

| | Grammar alone | Gemma 4 alone | **Both together** |
|---|---|---|---|
| Normal orders | 21/24 | 23/24 | **24/24** |
| Tricky sentences | 10/14 | 11/14 | **14/14** |
| Total | 31/38 | 34/38 | **38/38** |
| Typical time per order | 13 ms | 4 s | **25 ms** |
| Sent to the model | — | all | 6 of 38, answered in 1.9 to 7.2 s |

Neither one is enough alone: each fails exactly where the other gets it right.
I tried two smaller models first:
- **Qwen3 0.6B** copied the examples it was given instead of understanding.
- **Gemma 3 1B** did not follow the answer format and crashed.

The test app I used for these measurements, **llm-bench-release.apk**, is in
the shared Drive. It is a developer tool, not part of the product.

**What it costs, and how it is contained.**
- **Download: 2.6 GB.** That is too much for the app's installation file, so
  the model is an optional download from Settings ("Understand complex
  sentences"). It resumes if interrupted and checks for space first. Without
  it, Secret World works with the grammar alone.
- **Memory: about 1.5 GB** while loaded.
- **It runs in its own process.** If the car runs short of memory, the system
  closes the model and not the app: the narration and the trip carry on.
- **It can be switched off** without deleting it.

**What is still open.**
- **The car's memory and storage**, and whether apps can use its graphics or AI
  chip. I have asked Hyundai/42dot.
- **One warning sign.** In one emulator test, with the model loaded and Pleos's
  navigation open, the system closed Secret World itself; it reopened parked.
  This is the main reason to measure on a real car before relying on the model.
- **Gleo as well, not instead.** If Pleos approves it, three functions would
  let drivers reach Secret World from Gleo: plan an itinerary, tell me about a
  place, take me there.
- **A cloud model** remains the fallback if the car cannot host Gemma 4. It
  would only handle what the grammar does not understand, after a privacy
  review.

### Why, for now, there is a second navigation app

Pleos's navigation works with Secret World from start to finish, **but only
calculates routes in South Korea.** From Rome or Cartagena it answers with a
route search error. Our content and languages point to Italy, Spain and Latin
America. I asked Hyundai/42dot which navigation app and maps the cars there
will have, and there is no answer yet. Until there is, a trip outside Korea
could not be tested or shown.

So Settings now has a **Navigation app** option:
- **Pleos**, which is the default and unchanged;
- or any installed app that accepts a destination, such as Organic Maps, Waze
  or Google Maps.

On the emulator I installed Organic Maps with the offline map of Lazio. The
driving route from the Colosseum to the Pantheon comes out ready. The trip is
built to carry on with the other app in front, although arriving at a stop
could not be simulated yet:
- Secret World follows the car's position in the background to notice each
  arrival;
- it offers the next stop in a notification that opens the route when
  tapped. Android does not let an app bring another one to the front by
  itself.

This is **temporary on purpose**:
- **It costs two permissions**, background location and notifications, and
  Pleos's review rejects permissions it has not approved.
- **When Hyundai/42dot answer**, there are two outcomes:
  - if the cars in our markets have a navigation app that NaviHelper reaches,
    the option and its permissions go;
  - if Pleos allows other navigation apps there, it stays as a real feature.

Either way, Pleos's own navigation remains the default.

### Our own map, without Mapbox

No navigation app lets Secret World put its places on its map. So Secret World
shows them on its own map, built with open-source software on OpenStreetMap
data, and leaves routes to the navigation. Mapbox is gone because we have no
licence for it. The servers behind the map, the searches and the routes can now
be swapped for our own or a paid provider without touching the app. The public
ones would not hold up under real traffic, and choosing them is still a
business decision.

### Whose voice, whose ears

- **Speaking.** Pleos's voice speaks English and Spanish, and Secret World uses
  it. There is no Italian voice in Pleos, so Secret World brings its own. Its
  licence still has to be confirmed for commercial use, and that blocks
  publishing in Italian.
- **Listening.** Secret World brings its own speech recognition, because
  Pleos's on-device recognition is still marked "Coming Soon". If we may
  publish with it, it will replace ours in English and Spanish, and the app will
  be 103 MB smaller.

## Part 4 · A proposal: launch on Android Auto first

Our plan so far was Pleos first, then Android Auto, then CarPlay, because Pleos
is the only platform where the app runs in the car itself and can do
everything. After these weeks on Pleos, I think we should change the order.
There are three reasons.

**1. On Pleos we cannot test for real.** We have no car and no development
unit. Everything in this document was tested on an emulator, and Part 2 lists
what an emulator cannot show. Before we can publish on Pleos, a real car has to
confirm several things:
- the speed of the AI model;
- the microphone with road noise;
- arriving at stops.

Today we have no date for any of them.

**2. On Pleos we cannot start earning soon.** Several questions are still
open:
- its App Market has not opened in our markets;
- its share of sales and its payment rules have not been published;
- linking a driver's Secret World account in the car still has to be built.

**3. The rest depends on answers we don't have:**
- whether its navigation will calculate routes in our markets;
- how much memory the car gives an app;
- whether we can publish with its voice.

None of that is in our hands. Meanwhile, most of what we built does not depend
on Pleos at all.

### What carries over

The heart of Secret World is written so that it does not depend on Pleos:
- **understanding the driver:** the fixed rules, the AI model and the
  conversation;
- **the content:** the catalogue, Wikipedia, photos and searches;
- **the trip:** itineraries, the trip told as a story, the cues when passing
  places, and working without coverage;
- **the voice:** speaking and listening.

On another Android platform, all of this is reused as it is.

### Android Auto

Android Auto runs on the driver's phone and shows the app on the car's screen.
Google accepts "point of interest" apps that can be used while driving, and
Secret World fits that category. Apps can also listen through the car's
microphone.

**We can test it completely, in real cars.** Android Auto works with any
compatible car and an ordinary phone, so we can test with our own:
- real drives, with real speed, GPS, road noise and areas without coverage;
- the trip told as a story, the cues when passing places, and arriving at
  stops, which today no emulator can show;
- for quick checks, Google's free simulator of the car screen, which runs on
  a laptop.

From then on, every video we send you can come from a real car.

**We can earn from it quickly.** Android Auto is not a separate app: it is part
of the phone app.
- **The same app.** Car support is added to the Android version of Secret
  World that is already on Google Play. Current users get it with an
  update, and there is no new store to wait for.
- **The same subscription.** The guide in the car can be a premium feature of
  the subscription we already sell on the phone. There is no new payment
  system, no unknown share of sales and no code to link an account, because
  the phone is already signed in.
- **A reason to subscribe and stay.** A guide that talks to you while you drive
  is easy to understand and easy to show, which makes it a strong argument for
  the subscription.

**It removes our two biggest blockers on Pleos:**
- **Navigation works everywhere.** The route goes to Google Maps or Waze, which
  calculate routes in Italy, Spain and Latin America. The second navigation
  app we added for Pleos is simply how Android Auto works.
- **The AI model has more room.** A modern phone has more memory than the
  emulator leaves free on Pleos.

**It reaches the cars that exist today.** Nearly every new car supports
Android Auto, and so do millions already on the road. Pleos only reaches
Hyundai, Kia and Genesis cars from 2026 onwards.

**What it costs.**
- **New car screens.** Android Auto does not allow free-form screens: the
  screens on the car are built from Google's templates. The car screens have
  to be built again with them, but everything behind them stays the same.
- **The map.** The system draws it, with a limited number of places on it.
- **No car data.** The app knows nothing about the car beyond what the phone
  can tell.

The product is plainer to look at, but it is the same guide, by voice, with
the same content.

**The same work also opens a second door.** Cars with Google built in run
Android Automotive with Google Play in the car itself: Volvo, Polestar,
Renault, GM and others. The same template-based app can be published there
from the same code. There it is installed in the car, so it would need the
account linking that Pleos needs too.

### CarPlay and the iPhone app

Since iOS 26.4, CarPlay accepts **voice-based conversational apps**. ChatGPT
and Perplexity already use this category, and Secret World, which works by
talking, fits it. As on Android Auto, it would be part of the existing iPhone
app and sold with the same subscription.

It has two advantages over Pleos:
- **We get answers quickly.** Apple has a published process for requesting
  the voice-based permission, and it reviews each request. With Pleos, our
  main questions have been waiting for weeks.
- **It can be tested in real cars, too.** Any iPhone works with any car that
  has CarPlay, and Apple's development tools include a CarPlay simulator.

The limits:
- Apple grants the permission case by case;
- the app has to open straight into voice, with at most three screens;
- it must be written in Swift, inside the existing iPhone app.

Moving to Swift is not starting over. The hard part is already solved on
Android:
- how to understand drivers;
- what Secret World says and when;
- how a trip is told;
- how it works without coverage.

On the iPhone that is a translation of work that has been designed and
tested, not new design. Some of the core could also be shared directly with
Kotlin Multiplatform, which I would evaluate at the start.

### What I recommend

1. **Android Auto first, inside the existing Android app.**
   - It needs the least new work and has the largest reach.
   - It can be tested completely in real cars.
   - It can be sold from the first day as part of the subscription.
   - No third party has to answer us before we start.
2. **CarPlay second, inside the existing iPhone app.**
   - We ask Apple for the voice-based permission now, so the answer arrives
     while we build Android Auto.
   - With the Android version as the base, the move to Swift is a
     translation, not a new design.
   - It reaches iPhone users, with the same subscription.
3. **Pleos when Hyundai/42dot answer.** The work is done and does not get
   lost, and Pleos remains the most complete version of the product. What we
   learn in real cars with Android Auto and CarPlay also improves it.

This changes the order we had agreed, so it is a decision for us to take
together.

## Waiting on Hyundai/42dot

Several of the decisions above stay provisional until these are answered.

| Question | What it decides |
|---|---|
| Which navigation app and maps the cars in Italy, Spain and Latin America will have | Whether the second navigation app stays |
| How much memory and storage an app has, and access to the graphics or AI chip | Whether Gemma 4 runs on the car, or a cloud model is needed |
| Whether Gleo Interface can take more than three functions, or other languages | How far Gleo can complement our model |
| Whether we can publish with Pleos's voice and listening | Whether our own recognition stays |
| Access to a car or a development unit | Real timings, memory use and arrival at stops |
