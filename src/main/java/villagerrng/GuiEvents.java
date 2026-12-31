package villagerrng;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiMerchant;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.village.MerchantRecipeList;
import net.minecraftforge.client.event.GuiScreenEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

/** Adds the RNG crack button to the top right of the villager trade screen. */
public final class GuiEvents {
    static final int CRACK_BUTTON_ID = 19001;

    @SubscribeEvent
    public void onInit(GuiScreenEvent.InitGuiEvent.Post event) {
        GuiScreen gui = event.getGui();
        if (!(gui instanceof GuiMerchant)) return;
        int w = 76;
        GuiButton button = new GuiButton(CRACK_BUTTON_ID, gui.width - w - 4, 4, w, 20, "RNG Crack");
        event.getButtonList().add(button);
    }

    @SubscribeEvent
    public void onAction(GuiScreenEvent.ActionPerformedEvent.Post event) {
        if (!(event.getGui() instanceof GuiMerchant)) return;
        if (event.getButton().id != CRACK_BUTTON_ID) return;
        GuiMerchant gui = (GuiMerchant) event.getGui();
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.player == null || mc.world == null) return;
        MerchantRecipeList list = gui.getMerchant() == null ? null : gui.getMerchant().getRecipes(mc.player);
        if (list == null || list.isEmpty() || Listener.offers.isEmpty()) {
            VillagerRng.chat("Villager trades are not loaded yet. Click again in a moment.");
            return;
        }
        if (VillagerRng.control != null) {
            VillagerRng.chat("Search running; press F7 to stop.");
            return;
        }
        mc.displayGuiScreen(new CrackScreen(gui));
    }
}
