package com.grove.Service;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * The Grove Trail's scenarios: the hazards of crossing the frontier in the 1800s, with
 * the odd stylist's opportunity. One is dealt for each turn, always with exactly four
 * options. Each option has a base chance (out of 100) of going well, which
 * {@link TrailOdds#chance} moves for whoever is behind or ahead; 100 means it always goes
 * the good way. Players see only the options, never the odds or outcomes.
 */
public final class TrailScenarios {

	private TrailScenarios() {}

	/** Who can be dealt a scenario: anyone, only parties of 2 or more, or one way of getting around. */
	public enum Who { ANY, PARTY, WALK, DONKEY, HORSE, WAGON }

	/** What an option needs before it can be picked. */
	public enum Needs { NOTHING, WAGON, CARROTS, PLAYLIST }

	/**
	 * What happens to the party. {@code move} multiplies this turn's miles (0 = lose a turn);
	 * {@code coins} is for the whole party, split evenly; {@code luck} is odds points for the next scenario.
	 */
	public static final class Fx {
		public final String text;
		public double move = 1;
		public int miles, food, coins, luck, wheels, shoes, carrots;
		public boolean breakWagon, throwShoe, puppy, cureHangry, horseForDonkey;
		/** An oddity from the snake oil salesman, now the party's. */
		public Oddity gain;

		Fx(String text) { this.text = text; }

		Fx move(double m) { move = m; return this; }
		Fx miles(int n) { miles = n; return this; }
		Fx food(int n) { food = n; return this; }
		Fx coins(int n) { coins = n; return this; }
		Fx luck(int n) { luck = n; return this; }
		Fx wheels(int n) { wheels = n; return this; }
		Fx shoes(int n) { shoes = n; return this; }
		Fx carrots(int n) { carrots = n; return this; }
		Fx breakWagon() { breakWagon = true; return this; }
		Fx throwShoe() { throwShoe = true; return this; }
		Fx puppy() { puppy = true; return this; }
		Fx cureHangry() { cureHangry = true; return this; }
		Fx horseForDonkey() { horseForDonkey = true; return this; }
		Fx gain(Oddity o) { gain = o; return this; }
	}

	/** {@code cost} is paid up front (by each person when {@code costEach}); without the coins, the bad outcome happens. */
	public static final class Option {
		public final String label;
		public final int base;
		public final Fx good, bad;
		public boolean isDefault;
		public Needs needs = Needs.NOTHING;
		/** Provisions this option uses up front (selling them, throwing bacon). It isn't offered without them. */
		public int foodNeeded;
		public int cost;
		public boolean costEach;

		Option(String label, int base, Fx good, Fx bad) {
			this.label = label;
			this.base = base;
			this.good = good;
			this.bad = bad;
		}

		Option def() { isDefault = true; return this; }
		Option needs(Needs n) { needs = n; return this; }
		Option usesFood(int n) { foodNeeded = n; return this; }
		Option cost(int n) { cost = n; return this; }
		Option costEach(int n) { cost = n; costEach = true; return this; }

		public boolean sure() { return base >= 100; }
	}

	public record Scenario(String key, Who who, String text, List<Option> options) {
		/** The option used when nobody answers. */
		public int defaultOption() {
			for (int i = 0; i < options.size(); i++) if (options.get(i).isDefault) return i;
			return 0;
		}
	}

	private static Fx fx(String text) { return new Fx(text); }

	private static Option o(String label, int base, Fx good, Fx bad) { return new Option(label, base, good, bad); }

	/** An option that always goes one way. */
	private static Option sure(String label, Fx result) { return new Option(label, 100, result, result); }

	private static Scenario s(String key, Who who, String text, Option... options) {
		return new Scenario(key, who, text, List.of(options));
	}

	private static final Fx NOTHING = fx("Nothing happens. The trail goes on.");

	public static final List<Scenario> ALL = List.of(
		// The trail.
		s("river", Who.ANY, "You reach a wide, muddy river.",
			o("Ford it", 55, fx("Across with dry boots, somehow.").miles(20), fx("The current takes 3 provisions.").food(-3)),
			o("Build a raft", 60, fx("It floats.").miles(10), fx("The raft was more of a suggestion.").move(0)),
			o("Pay the ferryman, 40 coins", 95, fx("Safely across."), fx("The ferryman was drunk.").move(0.5)).cost(40).def(),
			o("Search upstream for a shallow crossing", 70, fx("Found one.").miles(-10), fx("There isn't one.").miles(-40))),
		s("pond", Who.ANY, "The water barrel is nearly empty. There's a green pond nearby.",
			o("Drink from the pond", 45, fx("Refreshing, if a bit chewy.").miles(10), fx("Dysentery.").move(0)),
			o("Boil it first", 90, fx("Safe.").move(0.75), fx("No dry wood anywhere.").move(0.5)).def(),
			o("Dig for a spring", 55, fx("Clear, cold water.").miles(20), fx("You dig a very nice hole.").move(0.5)),
			o("Push on thirsty", 60, fx("You find a creek by sundown.").miles(20), fx("You collapse in the shade.").move(0))),
		s("cholera", Who.ANY, "A family camped ahead has cholera.",
			o("Help nurse them", 40, fx("They pull through and share 4 provisions.").food(4), fx("You catch it.").move(0)),
			o("Give them medicine, 50 coins", 80, fx("They recover. The trail feels kinder. Your luck is looking up.").luck(15), fx("The medicine was mostly whiskey.")).cost(50),
			o("Camp far upwind", 90, fx("").miles(-10), fx("Far upwind is very far.").miles(-20)).def(),
			o("Leave at once", 70, fx("").miles(10), fx("You leave the cook pot behind. -1 provision.").food(-1))),
		s("buffalo", Who.ANY, "A buffalo herd stretches to the horizon.",
			o("Hunt one", 50, fx("Fresh meat. +6 provisions.").food(6), fx("It hunts you instead.").move(0)),
			o("Wait for them to pass", 90, fx("").move(0.5), fx("It's a very big herd.").move(0)).def(),
			o("Ride straight through", 35, fx("").miles(30), fx("Stampede. -3 provisions.").food(-3).miles(-20)),
			o("Trade with buffalo hunters, 30 coins", 80, fx("+3 provisions.").food(3), fx("+1 provision of questionable meat.").food(1)).cost(30)),
		s("prairiefire", Who.ANY, "Smoke on the horizon. A prairie fire is heading your way.",
			o("Outrun it", 45, fx("").miles(40), fx("It's faster. -3 provisions.").food(-3).miles(-20)),
			o("Set a backfire", 60, fx("Clever. Nothing of yours burns."), fx("You set your own camp alight. -2 provisions.").food(-2).move(0.5)),
			o("Shelter in a creek bed", 90, fx("Damp, but alive.").move(0.5), fx("").move(0)).def(),
			o("Pray", 30, fx("The wind turns.").miles(10), fx("It doesn't. -2 provisions.").move(0).food(-2))),
		s("rattlesnake", Who.ANY, "A rattlesnake is coiled in your bedroll.",
			o("Shoot it", 60, fx("Supper. +1 provision.").food(1), fx("You shoot the bedroll.").move(0.75)),
			o("Wait for it to leave", 85, fx("").move(0.75), fx("It's very comfortable there.").move(0.5)).def(),
			o("Grab it by the tail", 20, fx("It's impressed.").miles(20), fx("Bitten.").move(0)),
			sure("Burn the bedroll", fx("A cold night.").miles(-10))),
		s("hail", Who.ANY, "Black clouds, then hail the size of hen's eggs.",
			o("Push on", 40, fx("").miles(20), fx("Battered and bruised, and any wagon breaks down.").move(0).breakWagon()),
			o("Hunker down and wait", 90, fx("").move(0.5), fx("").move(0)).def(),
			o("Shelter under a rocky ledge", 70, fx("").move(0.75), fx("The ledge leaks hail, and any wagon breaks down.").move(0).breakWagon()),
			o("Race for the trees", 55, fx("").miles(10), fx("-1 provision.").move(0.5).food(-1))),
		s("lost", Who.ANY, "The trail markers have vanished. There is no road out here.",
			o("Follow the sun west", 60, fx("").miles(20), fx("The sun moves. Who knew.").miles(-30)),
			o("Follow the river", 85, fx("").miles(-10), fx("The river wanders.").miles(-20)).def(),
			o("Climb a hill and look", 70, fx("There's the trail.").miles(10), fx("Just more hills.").move(0.5)),
			o("Trust your gut", 40, fx("Your gut was right.").miles(40), fx("Your gut was hungry.").miles(-50))),
		s("map", Who.ANY, "A fur trader offers to sell you a map of a shortcut.",
			o("Buy the map, 60 coins", 45, fx("A real shortcut.").miles(60), fx("It's a map of France.").miles(-20)).cost(60),
			o("Haggle him down, 20 coins", 50, fx("Bargain.").miles(40), fx("Insulted, he sells you the wrong half.")).cost(20),
			o("Trade him a haircut", 65, fx("He's a new man and draws you a better map.").miles(40), fx("He hates it and storms off.").miles(-20)),
			sure("Ignore him", NOTHING).def()),
		s("tonic", Who.ANY, "A medicine show rolls into camp selling Dr. Pettibone's Miracle Hair Tonic.",
			o("Buy a bottle, 50 coins", 35, fx("You have never looked better, and it shows in your stride.").move(2), fx("It's turpentine.")).cost(50),
			o("Heckle the doctor", 60, fx("The crowd tips you 30 coins.").coins(30), fx("He sets his dog on you.").move(0.5)),
			o("Offer to be his barber for a day", 65, fx("+150 coins.").move(0).coins(150), fx("+40 coins.").move(0).coins(40)),
			sure("Keep walking", NOTHING).def()),
		s("soldiers", Who.ANY, "A company of soldiers is camped by the trail. Their hair is a disgrace.",
			o("Cut the whole company", 70, fx("+250 coins.").move(0).coins(250), fx("+80 coins.").move(0).coins(80)),
			o("Just the captain", 85, fx("+60 coins.").coins(60), fx("He wanted a trim, not a removal. -20 coins.").coins(-20)),
			o("Sell them 2 provisions", 60, fx("+80 coins.").food(-2).coins(80), fx("They haggle hard. +20 coins.").food(-2).coins(20)).usesFood(2),
			sure("Move on", NOTHING).def()),
		s("wolves", Who.ANY, "Wolves circle camp after dark.",
			o("Keep the fire high all night", 85, fx("They give up by dawn."), fx("They make off with 2 provisions.").food(-2)).def(),
			o("Fire into the dark", 55, fx("They scatter."), fx("You hit the coffee pot. -1 provision.").food(-1)),
			o("Throw them some bacon", 75, fx("They take it and go. -1 provision.").food(-1), fx("They want more. -3 provisions.").food(-3)).usesFood(1),
			o("Howl back", 25, fx("They're confused and leave.").miles(10), fx("They are not confused. -3 provisions.").food(-3))),
		s("dysentery", Who.ANY, "You have dysentery.",
			o("Rest a day", 85, fx("").move(0.5), fx("").move(0)).def(),
			o("Drink the castor oil", 50, fx("Cured. Unpleasantly."), fx("You have died of dysentery. Just kidding.").move(0)),
			o("Keep walking", 40, fx("Mind over matter."), fx("Matter wins.").move(0)),
			o("See the barber-surgeon, 40 coins", 75, fx("Cured."), fx("He bleeds you anyway.").move(0.5)).cost(40)),
		s("abandoned", Who.ANY, "An abandoned wagon by the trail, half buried in dust.",
			o("Search it", 55, fx("A good spare wheel.").wheels(1), fx("A skunk lives there now.").move(0.5)),
			o("Take its provisions", 60, fx("+3 provisions.").food(3), fx("Spoiled. You're sick.").move(0.5)),
			o("Burn it for a warm night", 80, fx("A cozy night. Your luck is looking up.").luck(15), fx("The smoke draws mosquitoes.").miles(-10)),
			sure("Leave it be", NOTHING).def()),
		s("mosquitoes", Who.ANY, "Clouds of mosquitoes in the river bottoms.",
			o("Smear on mud", 75, NOTHING, fx("").miles(-10)).def(),
			o("Push through fast", 55, fx("").miles(20), fx("").miles(-20)),
			o("Burn green branches for smoke", 70, NOTHING, fx("Now you're smoked and bitten.").move(0.75)),
			o("Buy netting from a trader, 20 coins", 90, fx("Traveling in comfort.").miles(10), NOTHING).cost(20)),
		s("gold", Who.ANY, "Prospectors say there's gold in a creek nearby.",
			o("Pan for a day", 30, fx("Gold! +300 coins.").move(0).coins(300), fx("Fool's gold. +5 coins.").move(0).coins(5)),
			o("Sell them 2 provisions", 65, fx("+100 coins.").food(-2).coins(100), fx("+30 coins.").food(-2).coins(30)).usesFood(2),
			o("Cut their hair for gold dust", 60, fx("+120 coins.").move(0.5).coins(120), fx("+30 coins.").move(0.5).coins(30)),
			sure("Ignore it", fx("").miles(5)).def()),
		s("graves", Who.ANY, "A row of fresh graves by the trail. The markers all say \"Drank the water.\"",
			sure("Read every marker", fx("Sobering. Your luck is looking up.").luck(15).move(0.75)),
			o("Hurry past", 80, fx("").miles(10), fx("You trip over a marker.").miles(-10)).def(),
			o("Sing a hymn for them", 70, fx("Your luck is looking up.").luck(15), fx("").move(0.75)),
			o("Test the water yourself", 20, fx("It's fine now.").miles(10), fx("It was not fine.").move(0))),
		s("thieves", Who.ANY, "Horse thieves are said to be working this stretch.",
			o("Stand watch all night", 80, fx("Tired, but nothing's missing.").miles(-10), fx("You fell asleep. -40 coins.").coins(-40)).def(),
			o("Hide your coin in your boot", 70, NOTHING, fx("They check boots. -60 coins.").coins(-60)),
			o("Set a trap", 45, fx("You catch one. The reward is 150 coins.").coins(150), fx("You catch yourself.").move(0.5)),
			o("Travel by night instead", 50, fx("").miles(30), fx("You stumble into a gully. -1 provision.").move(0.5).food(-1))),
		s("trade", Who.ANY, "Another party of emigrants offers to trade.",
			o("Buy provisions, 40 coins", 90, fx("+4 provisions.").food(4), fx("+2 provisions.").food(2)).cost(40).def(),
			o("Sell 2 provisions", 80, fx("+60 coins.").food(-2).coins(60), fx("+20 coins.").food(-2).coins(20)).usesFood(2),
			o("Offer haircuts for provisions", 70, fx("+5 provisions.").move(0.5).food(5), fx("+1 provision.").move(0.5).food(1)),
			sure("Swap stories by the fire", fx("").miles(10))),
		s("duststorm", Who.ANY, "A dust storm blots out the sun.",
			o("Wait it out", 90, fx("").move(0.5), fx("").move(0)).def(),
			o("Rope everyone together and walk", 50, fx("").miles(10), fx("").miles(-20)),
			o("Navigate by compass", 60, fx("").miles(20), fx("The compass was upside down.").miles(-30)),
			o("Sing loudly", 35, fx("Everyone joins in. Your luck is looking up.").luck(15), fx("A mouthful of dust.").move(0.5))),
		s("brokenwheel", Who.ANY, "An emigrant family asks for help with a broken wheel.",
			o("Help them fix it", 65, fx("They share 2 provisions and a blessing.").food(2).luck(10), fx("It takes all day.").move(0)),
			o("Sell them your tools", 70, fx("+80 coins.").coins(80), fx("+20 coins.").coins(20)),
			o("Take their spare wheel \"for safekeeping\"", 40, fx("You have a spare wheel now.").wheels(1), fx("They chase you off.").miles(-20)),
			sure("Point them toward the fort", NOTHING).def()),
		s("lice", Who.ANY, "Everyone in camp has lice.",
			o("Shave every head in camp", 70, fx("Problem solved. They tip you 50 coins.").coins(50), fx("Nobody forgives you.").miles(-20)),
			o("Kerosene wash", 60, NOTHING, fx("").move(0.75)),
			o("Ignore it", 80, fx("").miles(-5), fx("").miles(-15)).def(),
			o("Sell your fine-tooth comb", 75, fx("+40 coins.").coins(40), fx("+10 coins.").coins(10))),
		s("wetgoods", Who.ANY, "Half your supplies got soaked crossing a creek.",
			o("Dry everything out", 90, fx("").move(0.75), fx("").move(0.5)).def(),
			o("Eat the wet stuff first", 70, NOTHING, fx("You're sick.").move(0.5)).usesFood(1),
			o("Sell it cheap at the next camp", 60, fx("+30 coins.").food(-2).coins(30), fx("+5 coins.").food(-2).coins(5)).usesFood(2),
			sure("Leave it and travel light", fx("-2 provisions.").food(-2).miles(10))),
		s("fourth", Who.ANY, "Independence Day. A camp of emigrants is celebrating.",
			o("Join the dance", 70, fx("A grand time. Your luck is looking up.").luck(15), fx("You step on the judge.").move(0.5)),
			o("Enter the shooting contest, 20 coins", 40, fx("You win the 150 coin purse.").coins(150), fx("You lose.")).cost(20),
			o("Do hair for the festivities", 75, fx("+120 coins.").move(0.5).coins(120), fx("+40 coins.").move(0.5).coins(40)),
			sure("Keep moving while they nap", fx("").miles(10)).def()),
		s("scout", Who.ANY, "A grizzled scout offers to guide you.",
			o("Hire him, 100 coins", 75, fx("He knows every shortcut.").miles(60), fx("He gets you lost.").miles(-20)).cost(100),
			o("Ask for directions only", 60, fx("").miles(20), fx("He lies for fun.").miles(-20)),
			o("Trade him a shave for directions", 65, fx("").miles(40), fx("He's touchy about his beard.").miles(-10)),
			sure("Decline", NOTHING).def()),
		s("rain", Who.ANY, "It rains for three days straight.",
			o("Wait it out", 90, fx("").move(0.5), fx("").move(0)).def(),
			o("Push through the mud", 45, fx("").miles(10), fx("Stuck in the mud to your knees.").move(0)),
			o("Build a proper shelter", 70, fx("").move(0.75), fx("It leaks.").move(0.5)),
			sure("Wash everyone's hair in it", fx("Everyone feels human again. Your luck is looking up.").luck(15).move(0.5))),
		s("grasshoppers", Who.ANY, "A swarm of grasshoppers descends on camp.",
			o("Cover the provisions", 85, NOTHING, fx("They get in anyway. -1 provision.").food(-1)).def(),
			o("Run", 60, fx("").miles(20), fx("They follow. -2 provisions.").food(-2)),
			o("Eat them", 35, fx("Crunchy. +3 provisions.").food(3), fx("Not crunchy.").move(0.5)),
			o("Fight them off", 40, fx("").miles(10), fx("They win. -3 provisions.").food(-3))),
		s("homestead", Who.ANY, "A homesteader's wife needs her hair done for church on Sunday.",
			o("Do her hair", 75, fx("+100 coins.").coins(100), fx("The curling iron was too hot. -20 coins.").coins(-20)),
			o("Ask for provisions instead", 80, fx("+3 provisions.").food(3), fx("+1 provision.").food(1)),
			o("Ask the way west", 90, fx("").miles(20), NOTHING).def(),
			sure("Keep riding", NOTHING)),
		s("grizzly", Who.ANY, "A grizzly bear stands between you and the way west.",
			o("Back away slowly", 85, fx("").move(0.75), fx("").move(0.5)).def(),
			o("Make yourself big", 55, fx("It leaves."), fx("It doesn't. Lose 3 provisions.").food(-3)),
			o("Play dead", 45, NOTHING, fx("It plays along for hours.").move(0)),
			o("Throw it the bacon", 75, fx("It takes it. -2 provisions.").food(-2), fx("It wants all of it. -4 provisions.").food(-4)).usesFood(2)),
		s("dog", Who.ANY, "A stray dog has been following you for miles.",
			o("Adopt it", 80, fx("A loyal companion. Better luck the rest of the way. It eats its share of the provisions.").puppy(), fx("It runs off with a provision.").food(-1)),
			o("Shoo it away", 90, NOTHING, fx("It takes it personally.").miles(-10)).def(),
			o("Give it a trim", 60, fx("It looks dashing. A settler pays 40 coins for it.").coins(40), fx("It bites.").move(0.75)),
			sure("Feed it once", fx("-1 provision. It wanders off happy.").food(-1)).usesFood(1)),

		// Only for one way of getting around.
		s("boots", Who.WALK, "Your boots have worn clean through.",
			o("Wrap your feet in rags", 75, NOTHING, fx("").move(0.6)).def(),
			o("Buy moccasins from a trader, 30 coins", 90, fx("Traveling in comfort.").miles(10), NOTHING).cost(30),
			o("Walk barefoot", 35, fx("Tough as leather.").miles(10), fx("").move(0)),
			o("Hitch a ride on a freight wagon", 55, fx("").miles(50), fx("He's going the other way.").miles(-30))),
		s("freighter", Who.WALK, "A freighter offers you a seat in exchange for a week of cooking.",
			o("Accept", 70, fx("").miles(60), fx("His mules hate you.").miles(5)),
			o("Offer haircuts instead", 65, fx("").miles(60), fx("").miles(10)),
			o("Ride on the tailgate without asking", 35, fx("").miles(60), fx("Thrown off.").move(0.5)),
			sure("Decline politely", NOTHING).def()),
		s("stubborn", Who.DONKEY, "Your donkey has stopped and will not move.",
			o("Offer it carrots", 95, fx("It moves. -1 carrots.").carrots(-1), fx("It eats the carrots and stays.").carrots(-1).move(0)).needs(Needs.CARROTS),
			o("Push it", 35, fx("It moves, offended."), fx("It sits on you.").move(0)),
			o("Wait it out", 85, fx("").move(0.75), fx("").move(0.5)).def(),
			o("Sing to it", 50, fx("It loves the high notes.").miles(10), fx("It hates the high notes.").move(0))),
		s("hat", Who.DONKEY, "Your donkey ate a missionary's hat.",
			o("Apologize", 90, fx("Forgiven.").move(0.75), fx("He wants 20 coins.").coins(-20)).def(),
			sure("Pay for the hat, 30 coins", fx("Square.")).cost(30),
			o("Blame another donkey", 40, NOTHING, fx("There is no other donkey. -40 coins.").coins(-40)),
			o("Offer him a haircut to make up for it", 70, fx("He tips you 30 coins.").coins(30), fx("He wanted the hat. -20 coins.").coins(-20))),
		s("rancher", Who.DONKEY, "A rancher's daughter offers to trade you a horse for your donkey.",
			o("Trade, plus 900 coins", 85, fx("You have a horse now.").horseForDonkey(), fx("It's a very old horse. It moves like a donkey.")).cost(900),
			o("Haggle, 600 coins", 40, fx("Deal. You have a horse now.").horseForDonkey(), fx("She keeps the coins and the horse. Lesson learned.")).cost(600),
			o("Offer a season of haircuts", 35, fx("She accepts. You have a horse now.").horseForDonkey(), fx("She laughs.").move(0.5)),
			sure("Keep the donkey", fx("It seems grateful.").miles(10)).def()),
		s("limping", Who.HORSE, "Your horse is limping.",
			o("Stop and check its hooves", 90, fx("A pebble.").move(0.75), fx("A loose shoe. Walking speed until you have horseshoes.").move(0.75).throwShoe()).def(),
			o("Push on", 45, fx("").miles(10), fx("A thrown shoe. Walking speed until you have horseshoes.").throwShoe()),
			sure("Rest it a day", fx("It's fine.").move(0)),
			o("Try a poultice", 60, NOTHING, fx("It smells terrible and doesn't help.").move(0.5))),
		s("tumbleweed", Who.HORSE, "A tumbleweed spooks your horse.",
			o("Calm it down", 70, NOTHING, fx("Spooked anyway.").move(0)).def(),
			o("Gallop past", 40, fx("").miles(30), fx("Bolted the wrong way.").move(0).miles(-20)),
			o("Get down and lead it", 90, fx("").move(0.75), fx("").move(0.5)),
			o("Braid its mane to soothe it", 55, fx("It's never been so calm.").miles(10), fx("It is not a braid horse.").move(0.5))),
		s("axle", Who.WAGON, "A terrible creaking from the wagon axle.",
			o("Stop and tighten it", 85, fx("").move(0.75), fx("It breaks anyway.").breakWagon()).def(),
			o("Ignore it", 40, fx("It goes away."), fx("The axle snaps. The wagon breaks down.").breakWagon()),
			o("Lighten the load, dump 2 provisions", 75, fx("The creak stops. -2 provisions.").food(-2), fx("It breaks anyway, and you're 2 provisions lighter.").food(-2).breakWagon()).usesFood(2),
			o("Grease it with bacon fat", 60, fx("Smooth as butter. -1 provision.").food(-1), fx("Now it creaks and smells. -1 provision.").food(-1)).usesFood(1)),
		s("crossing", Who.WAGON, "A deep, fast river. The wagon will have to cross.",
			o("Ford it", 55, fx("Across, for free."), fx("You lose 3 provisions to the river.").food(-3)),
			o("Caulk the wagon and float it", 60, fx("").miles(20), fx("It sinks halfway. The wagon breaks down.").breakWagon()),
			o("Pay the ferry, 50 each", 95, fx("Safely across."), fx("The ferry is late.").move(0.5)).costEach(50).def(),
			o("Find a shallower crossing", 70, fx("").miles(-10), fx("").miles(-40))),
		s("hill", Who.WAGON, "A hill so steep the wagon could roll away.",
			o("Lower it down with ropes", 85, fx("").move(0.5), fx("A rope snaps. The wagon breaks down.").breakWagon()).def(),
			o("Ride it down", 30, fx("Exhilarating.").miles(30), fx("Less exhilarating. The wagon breaks down.").breakWagon()),
			o("Unload everything and carry it", 90, fx("").move(0), fx("-1 provision.").move(0).food(-1)),
			o("Go around", 80, fx("").miles(-30), fx("").miles(-50))),

		// Party drama.
		s("whichway", Who.PARTY, "The party argues over which way to go.",
			o("Put it to a vote", 60, fx("Democracy wins.").miles(10), fx("It's a tie.").move(0.5)),
			o("Flip a coin", 50, fx("").miles(20), fx("Best two out of three.").move(0.5)),
			o("Let the oldest decide", 70, NOTHING, fx("Nobody admits to being oldest.").miles(-10)).def(),
			sure("Play the fiddle until everyone agrees", fx("Peace.").miles(20)).needs(Needs.PLAYLIST)),
		s("coffee", Who.PARTY, "Somebody forgot to pack the coffee.",
			o("Blame someone", 40, fx("They make it right. +2 provisions.").food(2), fx("A feud. -2 provisions.").food(-2).miles(-20)),
			o("Everyone chips in, 10 coins each", 90, fx("+3 provisions from the next camp.").food(3), fx("+1 provision.").food(1)).costEach(10).def(),
			o("Brew chicory root", 55, fx("Close enough.").miles(10), fx("Not close enough.").miles(-10)),
			sure("Go without", fx("Everyone is grim.").miles(-10))),
		s("bacon", Who.PARTY, "Somebody ate most of the bacon.",
			o("Investigate", 50, fx("The culprit confesses and buys 3 provisions.").food(3), fx("Everyone is a suspect. -1 provision.").food(-1).miles(-20)),
			o("Let it go", 90, fx("-1 provision.").food(-1), fx("-1 provision and a lot of feelings.").food(-1).miles(-5)).def(),
			o("Accuse the dog", 60, fx("Everyone agrees. Peace."), fx("There is no dog.").miles(-10)),
			o("Ration everything from now on", 70, fx("+2 provisions saved.").food(2), fx("Mutiny.").move(0.5)).usesFood(1)),
		s("trims", Who.PARTY, "Everyone trims each other's hair by the campfire.",
			o("Everyone trims everyone", 60, fx("You look amazing.").miles(30), fx("One part is crooked and nobody will say whose.").miles(-20)),
			o("Just a little off the ends", 90, fx("").miles(10), fx("").miles(-5)).def(),
			o("Matching hairstyles", 45, fx("The party has never been closer. Your luck is looking up.").luck(20), fx("Nobody likes it.").miles(-20)),
			sure("Sell the clippings to a wigmaker", fx("+30 coins.").coins(30))));

	public static final Map<String, Scenario> BY_KEY = ALL.stream().collect(Collectors.toMap(Scenario::key, Function.identity()));

	// The snake oil salesman and the crazy things his wares are for.

	/**
	 * What the snake oil salesman sells. Most of it is good for exactly one crazy thing on the
	 * trail (see {@link #WEIRD}); the rest ({@code guards} false) is good for nothing at all.
	 * Players can't tell which is which. The codes are short: they're stored in the scenario key.
	 */
	public enum Oddity {
		UFO("Alien Abduction Insurance", 150, true,
			"He hands you a very official-looking certificate with a gold seal. \"You'll thank me.\""),
		YETI("Sasquatch Repellent", 100, true, "A jar of something that smells like cloves and wet dog."),
		GHOST("Ghost-B-Gone Powder", 90, true, "A pouch of glittery powder. It hums faintly."),
		SERPENT("Sea Serpent Whistle", 80, true, "A bone whistle. When you blow it, nothing happens. \"Not yet,\" he says."),
		MOON("Full Moon Fur Tonic", 70, true, "A bottle labeled \"For Gentlemen With Hairy Problems.\""),
		WATCH("Pocket Watch That Runs Backward", 120, true, "It does run backward. That seems to be all it does."),
		TWISTER("Tornado Anchor", 110, true, "A very heavy anchor. Everyone groans."),
		COMB("Left-Handed Comb", 40, false, "It's an ordinary comb. He insists it isn't."),
		BOTTLE("Bottled Moonlight", 60, false, "It's an empty bottle with a cork in it."),
		HAT("Invisible Hat", 75, false, "He hands you nothing and says, \"It suits you.\""),
		ANTLER("Jackalope Antler Hair Tonic", 50, false, "It smells like turpentine and regret.");

		public final String label;
		public final int price;
		/** Saves you from one of the crazy things. False: it's a dud. */
		public final boolean guards;
		public final String bought;

		Oddity(String label, int price, boolean guards, String bought) {
			this.label = label;
			this.price = price;
			this.guards = guards;
			this.bought = bought;
		}

		/** Scaled like the trading post, so it costs about the same share of a day's sales. */
		public int price(double scale) {
			return Math.max(5, (int) Math.round(price * scale / 5.0) * 5);
		}
	}

	record Seller(String intro, String goodbye) {}

	static final List<Seller> SELLERS = List.of(
		new Seller("A painted wagon rattles up and out steps Professor Thaddeus Quackenbush, Purveyor of Marvels. "
			+ "\"Step right up! Three wonders no traveler should be without!\"", "\"Your loss, friend. Your loss.\""),
		new Seller("A woman in a feathered hat and a cape covered in stars blocks the trail. "
			+ "\"Madame Zelda sees danger in your future. Madame Zelda also has things for sale.\"",
			"Madame Zelda shakes her head slowly. \"I have seen how this ends.\""),
		new Seller("A man with a waxed mustache waves you down from a cart full of clinking bottles. "
			+ "\"Doc Bartholomew Fizz! Cures, charms, and certainties!\"", "\"Suit yourself. Fizz'll be around.\""));

	/** Scenario keys for a salesman's visit start with this: {@code pitch:<seller>:<code>,<code>,<code>}. */
	public static final String PITCH = "pitch:";

	/** A salesman offering these three oddities, plus "No thank you". */
	public static Scenario pitch(int seller, List<Oddity> items, double scale) {
		Seller who = SELLERS.get(Math.floorMod(seller, SELLERS.size()));
		List<Option> options = new java.util.ArrayList<>();
		for (Oddity o : items) {
			int price = o.price(scale);
			options.add(o("Buy the " + o.label + ", " + price + " coins", 100,
				fx("You now own the " + o.label + ". " + o.bought).gain(o),
				fx("He counts your coins twice, sniffs, and moves on to the next wagon.")).cost(price));
		}
		options.add(sure("No thank you", fx(who.goodbye())).def());
		String key = PITCH + Math.floorMod(seller, SELLERS.size()) + ":" + items.stream().map(Enum::name).collect(Collectors.joining(","));
		return new Scenario(key, Who.ANY, who.intro(), List.copyOf(options));
	}

	/**
	 * Something crazy that one oddity protects you from. With it, every choice ends in
	 * {@code saved} (and the oddity is used up); without it, the choices play out as usual,
	 * and most of them go badly.
	 */
	public record Weird(Oddity guard, Fx saved, Scenario scenario) {}

	private static Weird weird(Oddity guard, Fx saved, String key, String text, Option... options) {
		return new Weird(guard, saved, s(key, Who.ANY, text, options));
	}

	public static final List<Weird> WEIRD = List.of(
		weird(Oddity.UFO, fx("The beam lifts you, then stops. A tiny alien reads your Alien Abduction Insurance, groans, and sets you down "
				+ "80 miles further west. The insurance company pays 400 coins for your trouble.").miles(80).coins(400),
			"ufo", "A glowing saucer hums down out of the night sky. A beam of light lifts you clean off your feet.",
			o("Wave hello", 20, fx("They wave back, decide you aren't interesting, and set you down 40 miles west.").miles(40),
				fx("Abducted. They return you three days later, 200 miles back east, with a very strange haircut.").move(0).miles(-200)),
			o("Hide under the bedroll", 25, fx("The beam misses you. It takes the bedroll instead."),
				fx("The beam takes you, the bedroll, and 2 provisions. You turn up a week later, 200 miles back east.").move(0).miles(-200).food(-2)).def(),
			o("Offer them a haircut", 35, fx("The captain loves his new fade. They drop you 100 miles west as a tip.").miles(100),
				fx("They hate it. You wake up 200 miles back east with no eyebrows.").move(0).miles(-200)),
			o("Run", 15, fx("You're faster than a flying saucer. Who knew.").miles(20),
				fx("You are not faster than a flying saucer. They drop you 200 miles back east.").move(0).miles(-200))),
		weird(Oddity.YETI, fx("One whiff of Sasquatch Repellent and Bigfoot leaves at a dead run, dropping a sack of huckleberries. +4 provisions.").food(4),
			"bigfoot", "Something huge, hairy, and eight feet tall is going through your provisions in the moonlight.",
			o("Yell at it", 40, fx("It drops everything and lopes off into the pines."),
				fx("It yells back. You lose 4 provisions and most of your nerve.").food(-4).move(0.5)),
			o("Offer it a trim", 30, fx("It sits very still for a trim and leaves you a sack of huckleberries. +3 provisions.").food(3),
				fx("It does not want a trim. -4 provisions.").food(-4)),
			o("Play dead", 60, fx("It takes 2 provisions and pats you on the head.").food(-2),
				fx("It takes 5 provisions and your hat.").food(-5)).def(),
			o("Take its picture", 25, fx("Nobody will ever believe you, but you feel great. Your luck is looking up.").luck(15),
				fx("Blurry. And it ate 4 provisions while you fiddled with the camera.").food(-4))),
		weird(Oddity.GHOST, fx("You sprinkle Ghost-B-Gone Powder. Every ghost in town flees, and one drops a strongbox on the way out. +300 coins.").coins(300),
			"ghosttown", "A ghost town. Every door creaks open at once, and the saloon piano starts playing by itself.",
			o("Spend the night in the saloon", 30, fx("The ghosts deal you in at cards, and lose. +150 coins.").coins(150),
				fx("You wake up on the roof at noon, 2 provisions lighter.").move(0).food(-2)),
			o("Ride through fast", 60, fx("Nothing follows you. Probably.").miles(10),
				fx("Something follows you. Everything takes longer, and your luck turns.").move(0.5).luck(-15)).def(),
			o("Ask the ghosts the way west", 40, fx("A polite ghost in a bowler hat shows you a shortcut.").miles(50),
				fx("They point in four different directions.").move(0)),
			o("Give the piano player a haircut", 35, fx("He weeps with joy and vanishes for good, leaving you his tips. +100 coins.").coins(100),
				fx("Your scissors go right through him. He's very offended, and your luck turns.").move(0.5).luck(-15))),
		weird(Oddity.SERPENT, fx("You blow the Sea Serpent Whistle. It glides over, lets everyone climb on, and swims you 70 miles west.").miles(70),
			"serpent", "Something with a very long neck rises out of the river and looks at you thoughtfully.",
			o("Cross anyway", 35, fx("It's only curious. Across safely."),
				fx("It's hungry. It eats 3 provisions and the raft.").move(0).food(-3)),
			o("Wait for it to leave", 70, fx("It sinks back down after a while.").move(0.5),
				fx("It never leaves. You go the long way around.").miles(-40)).def(),
			o("Throw it some bacon", 60, fx("It likes bacon. It nudges you across. -1 provision.").food(-1).miles(30),
				fx("It likes bacon very much, and wants all of it. -3 provisions.").food(-3)),
			o("Sing to it", 30, fx("It sings back. It's beautiful. Your luck is looking up.").luck(15),
				fx("It does not care for your singing.").move(0))),
		weird(Oddity.MOON, fx("You rub Full Moon Fur Tonic into his coat. By midnight it's thick and glossy, and he's so grateful he pulls you 80 miles west before sunrise.").miles(80),
			"werewolf", "Full moon. A werewolf limps into camp, embarrassed about his patchy, thinning coat.",
			o("Climb a tree", 70, fx("He sulks below until sunrise, then shuffles off.").move(0.5),
				fx("He waits all night and eats 3 provisions.").move(0).food(-3)).def(),
			o("Compliment his coat", 40, fx("He brightens right up and guards camp all night. Your luck is looking up.").luck(15),
				fx("He knows you're lying. He chews up 2 provisions and a wagon wheel.").food(-2).breakWagon()),
			o("Give him a comb-over", 35, fx("It's a triumph. He trots off howling happily.").miles(20),
				fx("It is not a triumph. -3 provisions and some of your dignity.").food(-3)),
			o("Run", 30, fx("You're faster than you look.").miles(20),
				fx("He's faster than he looks. -3 provisions.").food(-3).move(0))),
		weird(Oddity.WATCH, fx("He sees your Pocket Watch That Runs Backward, gasps, and trades you a map from the future: a road that won't be built for a hundred years. +100 miles.").miles(100),
			"timetraveler", "A glowing outhouse appears out of thin air. A man in a shiny silver suit steps out and asks what year it is.",
			o("Tell him the truth", 50, fx("He thanks you and leaves a strange, crinkly packet of food. +3 provisions.").food(3),
				fx("He panics, borrows 100 coins \"for the future,\" and vanishes.").coins(-100)),
			o("Ask who wins the next election", 40, fx("He tells you. You win a bet at the next fort. +150 coins.").coins(150),
				fx("He tells you. You lose a bet at the next fort. -100 coins.").coins(-100)),
			o("Ask him for a ride", 25, fx("The outhouse lurches. You step out 120 miles west.").miles(120),
				fx("The outhouse lurches. You step out 120 miles east, two days ago.").move(0).miles(-120)),
			o("Back away slowly", 80, fx("He shrugs and steps back into the outhouse."),
				fx("The outhouse vanishes, and so does your cook pot. -1 provision.").food(-1)).def()),
		weird(Oddity.TWISTER, fx("You drop the Tornado Anchor. It holds you fast while the tornado empties a general store's shelves at your feet. +5 provisions.").food(5),
			"tornado", "The sky turns green. A tornado is coming straight for camp.",
			o("Lie flat in a ditch", 70, fx("It passes right over you.").move(0.5),
				fx("It takes 3 provisions with it.").move(0.5).food(-3)).def(),
			o("Tie everything down", 50, fx("Everything holds."),
				fx("Nothing holds. -3 provisions.").food(-3).breakWagon()),
			o("Outrun it", 30, fx("You actually outrun a tornado.").miles(30),
				fx("It picks you up and sets you down 100 miles back east.").move(0).miles(-100)),
			o("Let it take you", 35, fx("Wheee! It sets you down 120 miles west.").miles(120),
				fx("Wheee! It sets you down 120 miles east.").move(0).miles(-120))));

	public static final Map<String, Weird> WEIRD_BY_KEY = WEIRD.stream().collect(Collectors.toMap(w -> w.scenario().key(), Function.identity()));

	// Kept aboard the saucer: sometimes, instead of dropping you off, they keep you, and you have
	// to talk your way out over a few turns. Nobody moves while aboard; they feed you.

	/** What happens instead of a plain abduction when they decide to keep you. */
	public static final Fx KEPT_ABOARD = fx("The beam pulls you all the way up and the door seals behind you. "
		+ "A tall gray alien looks you over, checks a clipboard, and says one word: \"probe.\"").move(0);

	/** Talked your way out (or they got bored): set down far back east. */
	public static final Fx RELEASED = fx("They've had enough of you. The beam lowers you gently into a cornfield, 200 miles back east.").move(0).miles(-200);

	/** Scenario keys while aboard start with this. One a turn, in order; the last repeats. */
	public static final String ABOARD = "aboard";

	public static final List<Scenario> ABOARD_TURNS = List.of(
		s("aboard1", Who.ANY, "You're strapped to a cold metal table. A tall gray alien snaps on a long rubber glove and says \"probe\" again, "
				+ "more cheerfully this time. You need to talk your way out of here.",
			o("Explain that you're a licensed cosmetologist", 45, fx("They confer. One of them touches its own bald head thoughtfully. The glove comes off, for now.").move(0),
				fx("They don't know what a cosmetologist is. The glove stays on.").move(0)),
			o("Offer to cut their hair", 30, fx("The captain studies his reflection, then you. Nobody has ever offered him that before.").move(0),
				fx("They have no hair. They find this very offensive.").move(0)),
			o("Fake a terrible cough", 40, fx("They back away fast. Earth germs.").move(0),
				fx("They hand you a glowing lozenge. It tastes like pennies. The probe is back on.").move(0)),
			o("Ask to speak to the manager", 50, fx("A smaller, more tired alien arrives and agrees this has gone too far.").move(0),
				fx("There is no manager. There's never a manager.").move(0)).def()),
		s("aboard2", Who.ANY, "Another day aboard the saucer. They've fed you a glowing paste and keep talking about a "
				+ "\"second, more thorough examination.\"",
			o("Tell them all about Haystack Rock", 50, fx("They've been looking for a good landmark for years. They take a lot of notes and soften right up.").move(0),
				fx("They aren't interested in rocks.").move(0)).def(),
			o("Give the navigator a perm", 35, fx("They've never seen anything like it. The whole crew wants one.").move(0),
				fx("The perm solution melts a hole in the floor. Everyone is upset.").move(0)),
			o("Pretend you're the probe", 25, fx("They're confused enough to leave you alone all afternoon.").move(0),
				fx("They are not confused.").move(0)),
			o("Sing until they let you go", 40, fx("Nobody aboard can take any more of it.").move(0),
				fx("They love it. They want an encore. Then another.").move(0))),
		s("aboard3", Who.ANY, "They've started measuring you for a very large jar. This might be your last good chance.",
			o("Promise to tell everyone on Earth they're friendly", 55, fx("They like the sound of good press.").move(0),
				fx("They've heard that one before.").move(0)).def(),
			o("Give the captain a fade", 45, fx("He looks incredible, and he knows it.").move(0),
				fx("Your hand slips. You decide not to mention it.").move(0)),
			o("Tell them you taste terrible", 35, fx("They check. You do.").move(0),
				fx("They'd like to find out for themselves.").move(0)),
			o("Bribe them, 50 coins", 70, fx("Earth money! They've never had any.").move(0),
				fx("They eat the coins.").move(0)).cost(50)));

	public static final Map<String, Scenario> ABOARD_BY_KEY = ABOARD_TURNS.stream().collect(Collectors.toMap(Scenario::key, Function.identity()));

	/** The crazy thing an oddity protects you from, or null for a dud. */
	public static Weird weirdFor(Oddity o) {
		return WEIRD.stream().filter(w -> w.guard() == o).findFirst().orElse(null);
	}

	/** Any scenario by its key: the regular ones, the crazy ones, and a salesman's visit. Null if unknown. */
	public static Scenario find(String key, double scale) {
		if (key == null) return null;
		if (key.startsWith(PITCH)) {
			String[] parts = key.split(":");
			if (parts.length != 3) return null;
			try {
				List<Oddity> items = java.util.Arrays.stream(parts[2].split(",")).map(Oddity::valueOf).toList();
				return pitch(Integer.parseInt(parts[1]), items, scale);
			} catch (IllegalArgumentException e) {
				return null;
			}
		}
		Weird w = WEIRD_BY_KEY.get(key);
		if (w != null) return w.scenario();
		Scenario aboard = ABOARD_BY_KEY.get(key);
		return aboard != null ? aboard : BY_KEY.get(key);
	}
}
