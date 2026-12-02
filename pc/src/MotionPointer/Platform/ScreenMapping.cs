namespace MotionPointer.Platform;

/// <summary>화면 좌표 변환. Win32 호출과 분리해 다중 모니터 배치를 테스트할 수 있게 한다.</summary>
internal static class ScreenMapping
{
    /// <summary>
    /// 주 모니터 안의 정규화 좌표(0..65535)를 픽셀로 바꾼다.
    /// 윈도우에서 주 모니터의 왼쪽 위는 항상 가상 화면 좌표 (0, 0)이다. 가상 화면의 원점(SM_XVIRTUALSCREEN)은
    /// 주 모니터 왼쪽·위에 다른 모니터가 있으면 음수가 되므로 주 모니터 위치로 쓰면 안 된다.
    /// </summary>
    public static (int X, int Y) PrimaryPixel(ushort x, ushort y, int primaryWidth, int primaryHeight) =>
        ((int)Math.Round(x / 65535.0 * (primaryWidth - 1)),
         (int)Math.Round(y / 65535.0 * (primaryHeight - 1)));

    /// <summary>
    /// 가상 화면 픽셀을 MOUSEEVENTF_ABSOLUTE | MOUSEEVENTF_VIRTUALDESK 좌표(가상 화면 전체를 0..65535로 본 값)로 바꾼다.
    /// </summary>
    public static (int Dx, int Dy) ToVirtualDeskAbsolute(
        int x, int y, int virtualLeft, int virtualTop, int virtualWidth, int virtualHeight) =>
        ((int)Math.Round((x - virtualLeft) * 65535.0 / (virtualWidth - 1)),
         (int)Math.Round((y - virtualTop) * 65535.0 / (virtualHeight - 1)));
}
