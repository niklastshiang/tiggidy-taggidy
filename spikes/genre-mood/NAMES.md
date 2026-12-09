# The genres' names: a proposal for the owner

Task genre-mood-1 (SPEC-genre-mood 5), written by `names.py` on 2026-12-09. The table says what the app writes
for each of the model's 400 styles, and which of MusicBrainz's genres it takes at once. Nothing of it is built
yet: genre-mood-7 builds what the owner approves here. To change a line, change `RENAME`, `NONE` or the top
categories in `names.py` and run it again.

## 1. The count: what the new top categories do to the bar

Of 1744 songs in the owner's music on the PC, 1441 meet "Subgenre" today. With the seven new top
categories (EDM, Hip-Hop, Rap/Hip Hop, Folk, Country, Soul, Funk) **9** of them turn from met to missing; with the German
and Russian names too, 10. Their genre fields:

- 2 × "Folk"
- 1 × "Funk; Pop; Soul"
- 1 × "Hip Hop; R&B; Soul"
- 1 × "Dance; Edm; Electronic"
- 1 × "Рок"
- 1 × "Soul"
- 1 × "Dance; R&B; Soul"
- 1 × "Dance; Edm; Hip Hop"
- 1 × "Funk; Hip Hop; Pop"

The German and Russian names proposed (in the owner's music on the PC: Рок; the files
on the phone have more, tasks/todo.md): elektronisch, elektronische musik, klassik, klassische musik, volksmusik und country, электронная музыка, электроника, рок, поп, поп-музыка, хип-хоп, рэп, классика, классическая музыка, джаз, блюз, метал, регги, танцевальная музыка, фолк, кантри, соул, фанк, альтернатива, инди.

## 2. The model's 400 styles

348 become a genre, 9 are a top category and are never written, 43 are
none. The 348 styles give 328 genres, each with one spelling: MusicBrainz's in title case
where MusicBrainz has the genre.

### Not a genre (never written)

- Children's: Educational, Nursery Rhymes, Story
- Classical: Contemporary, Modern, Neo-Classical
- Electronic: Abstract, Bassline, Electro, Experimental, Halftime, Hip Hop, Leftfield
- Hip Hop: Conscious, DJ Battle Tool, Electro, Instrumental, Screw
- Non-Music: Audiobook, Comedy, Dialogue, Education, Field Recording, Interview, Monolog, Poetry, Political, Promotional, Radioplay, Religious, Spoken Word
- Pop: Ballad, J-pop, K-pop, Novelty, Parody, Vocal
- Rock: Experimental, Parody
- Stage & Screen: Musical, Score, Soundtrack, Theme

### A top category (never written; the next style is taken)

Blues / Rhythm & Blues, Classical / Classical, Electronic / Latin, Folk, World, & Country / Country, Folk, World, & Country / Folk, Funk / Soul / Funk, Funk / Soul / Rhythm & Blues, Funk / Soul / Soul, Reggae / Reggae

### Another name than the model's

| The model's style | The app writes | |
|---|---|---|
| Blues / Boogie Woogie | Boogie-Woogie |  |
| Electronic / Acid | Acid House |  |
| Electronic / Berlin-School | Berlin School |  |
| Electronic / Dance-pop | Dance-Pop |  |
| Electronic / Darkwave | Dark Wave |  |
| Electronic / Drum n Bass | Drum and Bass |  |
| Electronic / Future Jazz | Nu Jazz |  |
| Electronic / Ghetto | Ghetto House |  |
| Electronic / Hardcore | Hardcore Techno |  |
| Electronic / Hi NRG | Hi-NRG |  |
| Electronic / Hip-House | Hip House |  |
| Electronic / Italodance | Italo Dance |  |
| Electronic / Minimal | Minimal Techno |  |
| Electronic / Nu-Disco | Nu Disco |  |
| Electronic / Psy-Trance | Psytrance |  |
| Electronic / Rhythmic Noise | Power Noise |  |
| Electronic / Synth-pop | Synth-Pop |  |
| Electronic / Tribal | Tribal House |  |
| Folk, World, & Country / Hindustani | Hindustani Classical |  |
| Folk, World, & Country / Romani | Romani Music | not in MusicBrainz |
| Funk / Soul / P.Funk | P-Funk |  |
| Funk / Soul / Swingbeat | New Jack Swing |  |
| Hip Hop / Cut-up/DJ | Turntablism |  |
| Hip Hop / Gangsta | Gangsta Rap |  |
| Hip Hop / Hardcore Hip-Hop | Hardcore Hip Hop |  |
| Hip Hop / Jazzy Hip-Hop | Jazz Rap |  |
| Hip Hop / Ragga HipHop | Ragga Hip-Hop |  |
| Hip Hop / RnB/Swing | New Jack Swing |  |
| Hip Hop / Thug Rap | Gangsta Rap |  |
| Jazz / Avant-garde Jazz | Avant-Garde Jazz |  |
| Jazz / Bop | Bebop |  |
| Jazz / Fusion | Jazz Fusion |  |
| Jazz / Jazz-Rock | Jazz Rock |  |
| Jazz / Post Bop | Post-Bop |  |
| Jazz / Soul-Jazz | Soul Jazz |  |
| Jazz / Space-Age | Space Age Pop |  |
| Latin / Bossanova | Bossa Nova |  |
| Latin / Cha-Cha | Cha-Cha-Chá | not in MusicBrainz |
| Latin / Nueva Cancion | Nueva Canción |  |
| Pop / Bubblegum | Bubblegum Pop |  |
| Rock / Avantgarde | Avant-Garde |  |
| Rock / Brit Pop | Britpop |  |
| Rock / Crust | Crust Punk |  |
| Rock / Doo Wop | Doo-Wop |  |
| Rock / Goth Rock | Gothic Rock |  |
| Rock / Hardcore | Hardcore Punk |  |
| Rock / Post Rock | Post-Rock |  |
| Rock / Power Violence | Powerviolence |  |
| Rock / Prog Rock | Progressive Rock |  |
| Rock / Rock & Roll | Rock and Roll |  |
| Rock / Thrash | Thrash Metal |  |

### Kept as the model names them, and not in MusicBrainz's list

Harmonica Blues (Blues), Modern Electric Blues (Blues), Marches (Brass & Military), Military (Brass & Military), Choral (Classical), Impressionist (Classical), Neo-Romantic (Classical), Post-Modern (Classical), Romantic (Classical), Beatdown (Electronic), Bleep (Electronic), Jazzdance (Electronic), African (Folk, World, & Country), Catalan Music (Folk, World, & Country), Hillbilly (Folk, World, & Country), Laïkó (Folk, World, & Country), Nordic (Folk, World, & Country), Pacific (Folk, World, & Country), Volksmusik (Folk, World, & Country), Bass Music (Hip Hop), Modal (Jazz), Afro-Cuban (Latin), Beguine (Latin), Cubano (Latin), Son (Latin), Bollywood (Pop), Chanson (Pop), Light Music (Pop), Acoustic (Rock), Beat (Rock), Ethereal (Rock), Twist (Rock)

### Kept as the model names them, as MusicBrainz does

- Blues: Chicago Blues, Country Blues, Delta Blues, Electric Blues, Jump Blues, Louisiana Blues, Piano Blues, Texas Blues
- Brass & Military: Brass Band
- Classical: Baroque, Medieval, Opera, Renaissance
- Electronic: Acid House, Acid Jazz, Ambient, Big Beat, Breakbeat, Breakcore, Breaks, Broken Beat, Chillwave, Chiptune, Dark Ambient, Deep House, Deep Techno, Disco, Disco Polo, Donk, Downtempo, Drone, Dub, Dub Techno, Dubstep, Dungeon Synth, EBM, Electro House, Electroclash, Euro House, Euro-Disco, Eurobeat, Eurodance, Freestyle, Gabber, Garage House, Ghetto House, Glitch, Goa Trance, Grime, Hands Up, Happy Hardcore, Hard House, Hard Techno, Hard Trance, Hardstyle, House, IDM, Illbient, Industrial, Italo House, Italo-Disco, Juke, Jumpstyle, Jungle, Makina, Minimal Techno, Modern Classical, Musique Concrète, Neofolk, New Age, New Beat, New Wave, Noise, Power Electronics, Progressive Breaks, Progressive House, Progressive Trance, Schranz, Sound Collage, Speed Garage, Speedcore, Synthwave, Tech House, Tech Trance, Techno, Trance, Tribal House, Trip Hop, Tropical House, UK Garage, Vaporwave
- Folk, World, & Country: Bluegrass, Cajun, Canzone Napoletana, Celtic, Fado, Flamenco, Gospel, Highlife, Honky Tonk, Indian Classical, Polka, Raï, Soukous, Séga, Zouk, Éntekhno
- Funk / Soul: Afrobeat, Boogie, Contemporary R&B, Disco, Free Funk, Gospel, Neo Soul, New Jack Swing, Psychedelic, UK Street Soul
- Hip Hop: Boom Bap, Bounce, Britcore, Cloud Rap, Crunk, G-Funk, Grime, Horrorcore, Miami Bass, Pop Rap, Trap, Trip Hop, Turntablism
- Jazz: Afro-Cuban Jazz, Afrobeat, Big Band, Bossa Nova, Contemporary Jazz, Cool Jazz, Dixieland, Easy Listening, Free Improvisation, Free Jazz, Gypsy Jazz, Hard Bop, Jazz-Funk, Latin Jazz, Ragtime, Smooth Jazz, Swing
- Latin: Baião, Batucada, Bolero, Boogaloo, Charanga, Compas, Cumbia, Descarga, Forró, Guaguancó, Guajira, Guaracha, MPB, Mambo, Mariachi, Merengue, Norteño, Pachanga, Porro, Ranchera, Reggaeton, Rumba, Salsa, Samba, Son Montuno, Tango, Tejano, Vallenato
- Pop: City Pop, Europop, Indie Pop, Kayōkyoku, Music Hall, Schlager
- Reggae: Calypso, Dancehall, Dub, Lovers Rock, Ragga, Reggae-Pop, Rocksteady, Roots Reggae, Ska, Soca
- Rock: AOR, Acid Rock, Alternative Rock, Arena Rock, Art Rock, Atmospheric Black Metal, Black Metal, Blues Rock, Classic Rock, Coldwave, Country Rock, Death Metal, Deathcore, Deathrock, Depressive Black Metal, Doom Metal, Dream Pop, Emo, Folk Metal, Folk Rock, Funeral Doom Metal, Funk Metal, Garage Rock, Glam, Goregrind, Gothic Metal, Grindcore, Grunge, Hard Rock, Heavy Metal, Indie Rock, Industrial, Krautrock, Lo-Fi, Lounge, Math Rock, Melodic Death Metal, Melodic Hardcore, Metalcore, Mod, Neofolk, New Wave, No Wave, Noise, Noisecore, Nu Metal, Oi, Pop Punk, Pop Rock, Pornogrind, Post-Hardcore, Post-Metal, Post-Punk, Power Metal, Power Pop, Progressive Metal, Psychedelic Rock, Psychobilly, Pub Rock, Punk, Rockabilly, Shoegaze, Ska, Sludge Metal, Soft Rock, Southern Rock, Space Rock, Speed Metal, Stoner Rock, Surf, Symphonic Rock, Technical Death Metal, Viking Metal, Yé-Yé

## 3. MusicBrainz's genres

A genre MusicBrainz gives is taken at once when it is one of the table's: the genres of section 2 and those of
the owner's music below. Any other is taken only when the recording and its album have no precise one besides
it (rule 5, "not too detailed"). Never taken: the top categories, and the names of "Not a genre" above,
Experimental, Instrumental, Spoken Word and Electro among them. known.py also held Ambient to be too wide; here
it is a genre, as from the model (Claude's proposal).

### From the owner's music, added to the table (69 genres MusicBrainz has and the model has not)

Alternative Metal (89), Trap EDM (32), Frenchcore (21), Hybrid Trap (16), Brostep (15), Twerk (14), Groove Metal (13), Electronicore (12), Rap Rock (10), Dirty South (9), East Coast Hip Hop (9), Battle Rap (9), Alternative Hip Hop (8), Symphonic Metal (8), Southern Hip Hop (7), Political Hip Hop (7), Classical Crossover (6), Christian Rock (6), Industrial Metal (5), Dutch House (5), Contemporary Classical (4), Electropop (4), Euphoric Hardstyle (4), Bass House (3), Club (3), Conscious Hip Hop (3), Musical (3), Big Room House (3), Ambient Dub (3), Punk Rock (2), French House (2), Motown (2), Glam Rock (2), Future Bass (2), Complextro (2), Glitch Hop (2), Kawaii Metal (2), Baltimore Club (2), Orchestral (2), Melbourne Bounce (2), Moombahton (2), Moombahcore (2), Drumstep (2), Screamo (1), Poetry (1), Chicago Soul (1), Latin Pop (1), Digital Hardcore (1), Alternative Pop (1), Neurofunk (1), Footwork (1), Rave (1), Free Tekno (1), Jersey Club (1), Christian Hip Hop (1), Emo Rap (1), Industrial Hip Hop (1), Experimental Hip Hop (1), Christmas Music (1), Cinematic Classical (1), Medieval Metal (1), Production Music (1), Speed House (1), Alternative R&B (1), Progressive Pop (1), Classic Country (1), Rapcore (1), West Coast Hip Hop (1), Afrobeats (1)

### In the owner's music and no name the table writes (26 values)

Some are the model's own names for a genre the table spells otherwise (Gangsta, Hardcore, Italodance), some
are "Not a genre" above, some are in no list. The app leaves a field with such a value as it is (rule 2).

Electro (65), Hardcore (28), Gangsta (23), Halftime (14), Spoken Word (9), Experimental (9), Instrumental (8), Conscious (6), Bassline (6), Thug Rap (4), K-pop (4), Screw (3), Ballad (3), RnB/Swing (2), Rhythm & Blues (2), Modern (2), Contemporary (2), Filme/Videospiele (2), Italodance (1), Ragga HipHop (1), Ghetto (1), Filmmusik (1), Latin Music (1), Electro, Dance (1), K-Pop (1), Neo-Classical (1)

## 4. For the owner

1. Section 1: is the count acceptable, and are the German and Russian names the right ones?
2. "Another name than the model's": the lines marked "not in MusicBrainz" and the renames that join two styles
   (Gangsta and Thug Rap, Swingbeat and RnB/Swing, Rhythm & Blues as R&B, which is a top category) are Claude's
   guesses.
3. "Not a genre": the list is choose.py's, which the spike's numbers were measured with.
