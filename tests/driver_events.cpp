// Included by the host daemon harness after the production gesture methods.
static std::string replay_pad(bool scaled, bool f11) {
    P26Daemon d;
    d.clients.push_back(make_authed_client(37));
    client_tx[37].clear();
    d.ime_active = true;
    tick += 500000;
    const int scale = scaled ? 2 : 1;
    if (scaled) {
        d.pad_x_min = 90; d.pad_x_max = 90 + scale * DEFAULT_KBD_W;
        d.pad_y_min = -55; d.pad_y_max = -55 + scale * DEFAULT_KBD_H;
    }
    int64_t frame_time = tick;
    auto frame = [&](int x, int y, bool up = false) {
        frame_time += 9000;
        tick = frame_time;
        d.handle_touch_kbd_event({EV_ABS, ABS_MT_POSITION_X, d.pad_x_min + x * scale});
        d.handle_touch_kbd_event({EV_ABS, ABS_MT_POSITION_Y, d.pad_y_min + y * scale});
        if (f11) d.handle_touch_kbd_event({EV_ABS, ABS_MT_PRESSURE, (x % 2) * 67});
        if (up) d.handle_touch_kbd_event({EV_ABS, ABS_MT_TRACKING_ID, -1});
        d.handle_touch_kbd_event({EV_SYN, SYN_REPORT, 0});
        assert(d.slots[0].active == !up);
        if (f11 && !up) {
            // A stationary thumb can change pressure without a new XY point.
            tick += 3000;
            d.handle_touch_kbd_event({EV_ABS, ABS_MT_PRESSURE, 39});
            d.handle_touch_kbd_event({EV_SYN, SYN_REPORT, 0});
        }
    };
    d.handle_touch_kbd_event({EV_ABS, ABS_MT_TRACKING_ID, 1});
    frame(2420, 120);
    for (int k = 1; k <= 5; ++k) frame(2420, 120 + k * 80);
    for (int k = 1; k <= 6; ++k) frame(2420 - k * 215, 500 - k * 8);
    for (int k = 1; k <= 6; ++k) frame(1130 + k * 265, 452 - k * 52);
    frame(2720, 140, true);
    return client_tx[37];
}

static void check_drivers() {
    const auto legacy = replay_pad(false, false);
    assert(legacy.find("G_START 2420 120\n") != std::string::npos);
    assert(legacy.ends_with("G_END 2720 140\n"));
    assert(legacy.find("PULL_DIGIT") == std::string::npos);
    assert(replay_pad(false, true) == legacy);
    assert(replay_pad(true, true) == legacy);
    {
        P26Daemon high;
        high.handle_touch_kbd_event({EV_ABS, ABS_MT_SLOT, 9});
        high.handle_touch_kbd_event({EV_ABS, ABS_MT_TRACKING_ID, 37});
        int first = -1;
        assert(high.count_active_slots(&first, nullptr) == 1 && first == 9);
    }

    P26Daemon d;
    d.slot_count = 2;
    d.handle_touch_kbd_event({EV_ABS, ABS_MT_SLOT, 1});
    d.handle_touch_kbd_event({EV_ABS, ABS_MT_TRACKING_ID, 2});
    d.handle_touch_kbd_event({EV_ABS, ABS_MT_POSITION_X, 121});
    for (int invalid : {-1, 2, MAX_SLOTS}) {
        d.handle_touch_kbd_event({EV_ABS, ABS_MT_SLOT, invalid});
        d.handle_touch_kbd_event({EV_ABS, ABS_MT_POSITION_X, 500});
        d.handle_touch_kbd_event({EV_ABS, ABS_MT_TRACKING_ID, -1});
        assert(d.slots[1].active && d.slots[1].x == 121);
    }
    d.handle_touch_kbd_event({EV_ABS, ABS_MT_SLOT, 1});
    d.handle_touch_kbd_event({EV_ABS, ABS_MT_POSITION_X, 99999});
    d.handle_touch_kbd_event({EV_ABS, ABS_MT_POSITION_Y, -1});
    assert(d.slots[1].x == DEFAULT_KBD_W && d.slots[1].y == 0);
    d.handle_touch_kbd_event({EV_ABS, ABS_MT_TRACKING_ID, -1});
    d.handle_touch_kbd_event({EV_ABS, ABS_MT_PRESSURE, 125});
    assert(!d.slots[1].active);

    d.ime_active = true;
    d.swap_yz = false;
    // q30_keyboard.dtsi, MSC_SCAN = (row << 3) | column.
    constexpr int matrix[6][5] = {
        {KEY_Z, KEY_X, KEY_C, KEY_V, KEY_SPACE},
        {KEY_A, KEY_S, KEY_D, KEY_F, KEY_G},
        {KEY_Q, KEY_W, KEY_E, KEY_R, KEY_T},
        {KEY_Y, KEY_U, KEY_I, KEY_O, KEY_P},
        {KEY_H, KEY_J, KEY_K, KEY_L, KEY_BACKSPACE},
        {-1, KEY_B, KEY_N, KEY_M, KEY_ENTER}
    };
    for (int r = 0; r < 6; ++r) for (int c = 0; c < 5; ++c) {
        int key = matrix[r][c];
        if (key == -1) continue;
        sent_keys.clear();
        for (int v : {1, 0}) {
            d.handle_phys_kbd_event({EV_MSC, MSC_SCAN, (r << 3) | c});
            d.handle_phys_kbd_event({EV_KEY, key, v});
            d.handle_phys_kbd_event({EV_SYN, SYN_REPORT, 0});
        }
        assert(d.phys_keys_down == 0 && sent_keys.size() == 2);
        assert(sent_keys[0].code == key && sent_keys[0].value == 1);
        assert(sent_keys[1].code == key && sent_keys[1].value == 0);
    }
    d.clients.push_back(make_authed_client(38));
    d.gesture = TG_IME_GLIDE;
    for (int key : {KEY_UP, KEY_DOWN, KEY_LEFT, KEY_RIGHT}) {
        sent_keys.clear();
        for (int v : {1, 0}) {
            d.handle_touch_kbd_event({EV_KEY, BTN_TOUCH, v});
            d.handle_touch_kbd_event({EV_KEY, key, v});
            d.handle_touch_kbd_event({EV_SYN, SYN_REPORT, 0});
        }
        assert(sent_keys.size() == 2 && sent_keys[0].code == key && sent_keys[1].code == key);
        assert(sent_keys[0].value == 1 && sent_keys[1].value == 0);
    }
    assert(client_tx[38] == "G_CANCEL\n");
    client_tx.clear();
    trace.clear();
}
