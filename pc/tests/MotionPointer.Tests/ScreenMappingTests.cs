using MotionPointer.Platform;

namespace MotionPointer.Tests;

public class ScreenMappingTests
{
    [Fact]
    public void Primary_corners_map_to_primary_pixels()
    {
        Assert.Equal((0, 0), ScreenMapping.PrimaryPixel(0, 0, 1920, 1080));
        Assert.Equal((1919, 1079), ScreenMapping.PrimaryPixel(65535, 65535, 1920, 1080));
    }

    [Fact]
    public void Single_monitor_absolute_covers_full_range()
    {
        Assert.Equal((0, 0), ScreenMapping.ToVirtualDeskAbsolute(0, 0, 0, 0, 1920, 1080));
        Assert.Equal((65535, 65535), ScreenMapping.ToVirtualDeskAbsolute(1919, 1079, 0, 0, 1920, 1080));
    }

    [Fact]
    public void Secondary_monitor_on_the_right_keeps_primary_on_the_left_half()
    {
        // 주 1920x1080 + 오른쪽 보조 1920x1080 → 가상 화면 (0,0) 3840x1080
        var (px, py) = ScreenMapping.PrimaryPixel(65535, 65535, 1920, 1080);
        var (dx, dy) = ScreenMapping.ToVirtualDeskAbsolute(px, py, 0, 0, 3840, 1080);

        // 주 모니터 오른쪽 아래 끝은 가상 화면 너비의 절반 근처여야 한다(전체 오른쪽 끝이 아니라).
        Assert.InRange(dx, 32750, 32770);
        Assert.Equal(65535, dy);
    }

    [Fact]
    public void Secondary_monitor_on_the_left_shifts_virtual_origin()
    {
        // 왼쪽 보조 1920x1080 + 주 1920x1080 → 가상 화면 (-1920,0) 3840x1080. 주 모니터는 여전히 (0,0)에서 시작.
        var (px, _) = ScreenMapping.PrimaryPixel(0, 0, 1920, 1080);
        var (dx, _) = ScreenMapping.ToVirtualDeskAbsolute(px, 0, -1920, 0, 3840, 1080);

        // 주 모니터 왼쪽 끝은 가상 화면의 가운데다(가상 화면 왼쪽 끝 = 보조 모니터가 아니라).
        Assert.InRange(dx, 32760, 32780);
    }
}
