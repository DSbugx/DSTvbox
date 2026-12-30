package com.github.tvbox.osc.player.render;

import android.content.Context;

import xyz.doikki.videoplayer.render.IRenderView;
import xyz.doikki.videoplayer.render.RenderViewFactory;

public class V75GlRenderViewFactory extends RenderViewFactory {

    public static V75GlRenderViewFactory create() {
        return new V75GlRenderViewFactory();
    }

    @Override
    public IRenderView createRenderView(Context context) {
        return new V75GlRenderView(context);
    }
}
