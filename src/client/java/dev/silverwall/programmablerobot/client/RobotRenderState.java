package dev.silverwall.programmablerobot.client;

import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;

public final class RobotRenderState extends ArmedEntityRenderState {
    public String animationName = "animation.robot.idle";
    public float animationTime;
    public int upgradeMask;
    public String robotColor = "light_blue";
}
