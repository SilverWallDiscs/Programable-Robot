package dev.silverwall.programmablerobot.block;

import dev.silverwall.programmablerobot.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

public final class ComputerBlockEntity extends BlockEntity {
    public static final String DEFAULT_PROGRAM = """
            # Programmable Robot - main.py
            print("Robot connected. System ready.")
            """;

    private String mainPy = DEFAULT_PROGRAM;

    public ComputerBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.COMPUTER, pos, state);
    }

    public String getMainPy() {
        return mainPy;
    }

    public void setMainPy(String source) {
        if (source == null) {
            source = "";
        }
        this.mainPy = source.substring(0, Math.min(source.length(), 32_768));
        setChanged();
        if (level != null) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.putString("main_py", mainPy);
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        mainPy = input.getStringOr("main_py", DEFAULT_PROGRAM);
    }
}
