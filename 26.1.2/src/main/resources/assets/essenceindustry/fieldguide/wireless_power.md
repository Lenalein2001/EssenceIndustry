---
navigation:
  title: Wireless power
  position: 6
item_ids:
- essenceindustry:wireless_power_node
- essenceindustry:wireless_power_collector
- essenceindustry:wireless_power_controller
- essenceindustry:wireless_power_storage
---

# Wireless power

Craft two Suppliers. Put one back in the crafting grid by itself to turn it into a Collector. You can switch it back the same way.

<Recipe id="essenceindustry:wireless_power_node" />

<Recipe id="essenceindustry:switch_wireless_collector" />

Place the amber **Collector** against a generator or battery output. Place the cyan **Supplier** against a machine’s energy input. Each node checks all six sides automatically. You can sneak to place either one on a machine.

Your first pair joins your private Home network automatically. Add more nodes anywhere on this server, including other dimensions. Distance costs nothing. Both machines need to stay loaded.

## Set up a factory

Right-click your node with an empty hand. On **Home**, change its name, priority and transfer limit, then click **Apply**. The limit applies to the whole node each tick. **Bypass limit** sets the limit to zero. A machine or cable may still limit its own rate. Redstone settings take effect immediately.

Higher priorities go first. If two factories share a priority, the network rotates which one gets the first share. Use **Networks** to switch just this block to another network. Power already collected stays on the network when you pick up a node.

## Store spare power

<Recipe id="essenceindustry:wireless_power_storage" />

Each loaded **Wireless Power Storage** adds 1 billion FE to the network’s reserve. Collectors draw extra power to fill it. Suppliers use it when demand exceeds production. If you break, unload or switch a Storage block, the original network keeps its FE and can spend it. The block itself carries no charge.

## Manage a network

<Recipe id="essenceindustry:wireless_power_controller" />

Open your **Wireless Power Controller** to create a network with **+**, check statistics or edit your loaded nodes in **Connections**. Anyone sharing power can place their own Controller and join the same network. Only the player who placed a block can open it.

By default, you can own 10 networks, including Home. Joining someone else’s network doesn’t use a slot. If the server lowers the limit, you keep your networks. You’ll need a free slot to create a network or take ownership of one.

## Charge your gear

Keep a Controller loaded on the network and open **Wireless charging** on your Controller. Select the hotbar, main inventory, armor or offhand slots you want to charge, then click **Apply**. Machines get power first. You can charge from one network at a time. To stop, click **Turn all off** and **Apply**.

## Share power

In the Controller’s **Members** tab, invite a player by their online name. Members can connect nodes and charge their gear. Managers can also invite and remove regular members. Only the owner can appoint managers, transfer ownership or make the network public in **Network settings**. Anyone can take power from a public network with a Supplier. Guests need an invitation to charge items.

If a machine stops, check its chunk, network, energy input or output and redstone settings. Keep Collectors and Suppliers on separate cable lines to avoid loops. A sleeping connection may take a moment to notice a change.
