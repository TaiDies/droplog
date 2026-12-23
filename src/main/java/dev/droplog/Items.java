package dev.droplog;

import com.google.common.collect.ImmutableMultimap;
import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import com.mojang.authlib.properties.PropertyMap;
import dev.droplog.core.Catalog;
import dev.droplog.core.Text;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.item.component.ResolvableProfile;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** Catalog items as icons, and inventory stacks back to catalog items. */
public final class Items {
	/** A stack in the inventory: its catalog id (or null) and in-game name. */
	public record Found(String id, String name, String rarity) {
		public String key() {
			return id != null ? id : Text.norm(name);
		}
	}

	private static final Map<String, ItemStack> ICONS = new HashMap<>();

	private Items() {
	}

	public static ItemStack icon(Catalog catalog, String id) {
		return ICONS.computeIfAbsent(id, key -> build(catalog.item(key)));
	}

	/** Forget built icons, for example after the server resource pack changes. */
	public static void clearIcons() {
		ICONS.clear();
	}

	private static ItemStack build(Catalog.Item item) {
		if (item == null) {
			return new ItemStack(net.minecraft.world.item.Items.PAPER);
		}
		Catalog.Icon icon = item.icon();
		Identifier model = Identifier.tryParse(icon.model());
		ItemStack stack = new ItemStack(model == null ? net.minecraft.world.item.Items.PAPER
				: BuiltInRegistries.ITEM.getOptional(model).orElse(net.minecraft.world.item.Items.PAPER));
		if (icon.skull() != null) {
			UUID uuid = UUID.nameUUIDFromBytes(icon.skull().getBytes(StandardCharsets.UTF_8));
			PropertyMap properties = new PropertyMap(
					ImmutableMultimap.of("textures", new Property("textures", icon.skull())));
			stack.set(DataComponents.PROFILE, ResolvableProfile.createResolved(new GameProfile(uuid, "droplog", properties)));
		}
		if (icon.dye() != null) {
			stack.set(DataComponents.DYED_COLOR, new DyedItemColor(icon.dye()));
		}
		if (icon.glint()) {
			stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
		}
		// Hypixel's own art, only when its resource pack is loaded
		Identifier pack = icon.pack() == null ? null : Identifier.tryParse(icon.pack());
		if (pack != null && Minecraft.getInstance().getResourceManager()
				.getResource(Identifier.fromNamespaceAndPath(pack.getNamespace(), "items/" + pack.getPath() + ".json"))
				.isPresent()) {
			stack.set(DataComponents.ITEM_MODEL, pack);
		}
		return stack;
	}

	/** What a stack is, or null for an empty or nameless one. */
	public static Found identify(Catalog catalog, ItemStack stack) {
		if (stack.isEmpty()) {
			return null;
		}
		String name = Text.strip(stack.getHoverName().getString()).trim();
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		if (data == null) {
			String id = catalog.idForName(name);
			return id == null && !catalog.knows(name) ? null : new Found(id, name, "");
		}
		CompoundTag tag = data.copyTag();
		String id = tag.getStringOr("id", "");
		if (id.isEmpty()) {
			return null;
		}
		String rarity = "";
		switch (id) {
			case "ENCHANTED_BOOK" -> {
				CompoundTag enchants = tag.getCompoundOrEmpty("enchantments");
				if (enchants.keySet().size() == 1) {
					String enchant = enchants.keySet().iterator().next();
					id = enchant.toUpperCase(Locale.ROOT) + ";" + enchants.getIntOr(enchant, 1);
				}
			}
			case "PET" -> {
				try {
					var pet = JsonParser.parseString(tag.getStringOr("petInfo", "{}")).getAsJsonObject();
					id = "PET_" + pet.get("type").getAsString();
					rarity = rarityCode(pet.get("tier").getAsString());
				} catch (RuntimeException e) {
					return null;
				}
			}
			case "RUNE", "UNIQUE_RUNE" -> {
				CompoundTag runes = tag.getCompoundOrEmpty("runes");
				if (!runes.keySet().isEmpty()) {
					id = runes.keySet().iterator().next() + "_RUNE";
				}
			}
			default -> id = id.replace(':', '-');
		}
		if (catalog.item(id) == null) {
			String byName = catalog.idForName(name);
			id = byName != null ? byName : id;
		}
		return new Found(id, name, rarity);
	}

	private static String rarityCode(String tier) {
		return switch (tier) {
			case "COMMON" -> "f";
			case "UNCOMMON" -> "a";
			case "RARE" -> "9";
			case "EPIC" -> "5";
			case "LEGENDARY" -> "6";
			case "MYTHIC" -> "d";
			default -> "";
		};
	}
}
