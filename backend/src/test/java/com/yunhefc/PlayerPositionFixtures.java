package com.yunhefc;

/**
 * 测试球员档位的第二/第三位置：按第一位置取一组互不相同的固定值。
 */
final class PlayerPositionFixtures {

    private PlayerPositionFixtures() {
    }

    static int secondaryFor(int position) {
        return switch (position) {
            case 0 -> 1;
            case 1 -> 2;
            case 2 -> 1;
            default -> 1;
        };
    }

    static int thirdFor(int position) {
        return switch (position) {
            case 0 -> 2;
            case 1 -> 3;
            case 2 -> 3;
            default -> 2;
        };
    }
}
