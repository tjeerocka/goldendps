package com.goldendps.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

public class SameAttackTest
{
	@Test
	public void hitsplatsOfOneWeaponOnOneTargetInOneTickAreOneAttack()
	{
		SameAttack attacks = new SameAttack();
		assertFalse(attacks.belongsToLastAttack(10, "1:5", "Scythe of vitur"));
		assertTrue(attacks.belongsToLastAttack(10, "1:5", "Scythe of vitur"));
		assertTrue(attacks.belongsToLastAttack(10, "1:5", "Scythe of vitur"));
		assertFalse("next swing", attacks.belongsToLastAttack(15, "1:5", "Scythe of vitur"));
		assertFalse("other target", attacks.belongsToLastAttack(15, "1:6", "Scythe of vitur"));
		assertFalse("cannon in the same tick", attacks.belongsToLastAttack(15, "1:6", AttackSource.CANNON));
	}

	@Test
	public void aScytheSwingCountsOnceForAccuracy()
	{
		TargetDamage damage = new TargetDamage();
		damage.add(40, false, false);
		damage.add(20, false, true);
		damage.add(0, true, true);
		assertEquals(1, damage.hits);
		assertEquals(0, damage.misses);
		assertEquals(60, damage.damage);
		assertEquals(40, damage.biggestHit);
	}

	@Test
	public void aSwingIsAHitWhenAnyOfItsHitsLands()
	{
		TargetDamage damage = new TargetDamage();
		damage.add(0, true, false);
		damage.add(0, true, true);
		damage.add(12, false, true);
		damage.add(0, true, false);
		damage.add(0, true, true);
		assertEquals(1, damage.hits);
		assertEquals(1, damage.misses);
	}

	@Test
	public void aSwingFromAPartyMemberCountsOnceToo()
	{
		FightTracker tracker = new FightTracker();
		tracker.playerHit(0, "Ann", PlayerKind.PARTY, "1:5", 1, "Verzik Vitur", true, 40, false, "Scythe", false);
		tracker.playerHit(0, "Ann", PlayerKind.PARTY, "1:5", 1, "Verzik Vitur", true, 20, false, "Scythe", true);
		tracker.playerHit(0, "Ann", PlayerKind.PARTY, "1:5", 1, "Verzik Vitur", true, 10, false, "Scythe", true);
		TargetDamage ann = tracker.getCurrent().players.get("Ann").byTarget.get("1:5");
		assertEquals(1, ann.hits + ann.misses);
		assertEquals(70, ann.damage);
	}

	@Test
	public void thrallDamageCountsButNotForYourAccuracy()
	{
		FightTracker tracker = new FightTracker();
		tracker.playerHit(0, "Me", PlayerKind.LOCAL, "1:5", 1, "Vorkath", true, 30, false, "Scythe", false);
		tracker.playerHit(0, "Me", PlayerKind.LOCAL, "1:5", 1, "Vorkath", true, 3, false, AttackSource.GHOSTLY_THRALL, false);
		tracker.playerHit(0, "Me", PlayerKind.LOCAL, "1:5", 1, "Vorkath", true, 0, true, AttackSource.GHOSTLY_THRALL, false);
		PlayerStats me = tracker.getCurrent().players.get("Me");
		TargetDamage total = me.byTarget.get("1:5");
		assertEquals(33, total.damage);
		assertEquals("only the scythe", 1, total.hits + total.misses);
		TargetDamage thrall = me.sources().get(AttackSource.GHOSTLY_THRALL).get("1:5");
		assertEquals("the thrall's own accuracy in the breakdown", 1, thrall.hits);
		assertEquals(1, thrall.misses);
	}

	@Test
	public void eachKindOfThrallIsItsOwnSource()
	{
		assertEquals(AttackSource.GHOSTLY_THRALL, AttackSource.thrall("Resurrect Greater Ghost"));
		assertEquals(AttackSource.SKELETAL_THRALL, AttackSource.thrall("Resurrect Lesser Skeleton"));
		assertEquals(AttackSource.ZOMBIFIED_THRALL, AttackSource.thrall("Resurrect Superior Zombie"));
		assertTrue(AttackSource.isThrall("Skeletal thrall"));
		assertFalse(AttackSource.isThrall("Scythe of vitur"));
	}

	@Test
	public void aThrallBetweenScytheSplatsDoesNotSplitTheSwing()
	{
		SameAttack attacks = new SameAttack();
		PlayerStats stats = new PlayerStats();
		String key = "301:5";
		String weapon = "Scythe of vitur";
		String thrall = AttackSource.GHOSTLY_THRALL;
		stats.addHit(key, 0, true, weapon, attacks.belongsToLastAttack(5, key, weapon));
		stats.addHit(key, 3, false, thrall, attacks.belongsToLastAttack(5, key, thrall));
		stats.addHit(key, 20, false, weapon, attacks.belongsToLastAttack(5, key, weapon));
		TargetDamage total = stats.byTarget.get(key);
		assertEquals(23, total.damage);
		assertEquals(1, total.hits);
		assertEquals(0, total.misses);
	}
}
