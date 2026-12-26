package com.limelight.nvstream;

public interface NvConnectionListener {
    enum HostStage {
        CHECK_HOST, QUIT_APP, START_APP, RESUME, WAIT_FOR_BRIDGE
    }

    default void hostStageStarting(HostStage stage) {}

    void stageStarting(String stage);
    void stageComplete(String stage);
    void stageFailed(String stage, int portFlags, int errorCode);

    void connectionStarted();
    void connectionTerminated(int errorCode);
    void connectionStatusUpdate(int connectionStatus);

    void displayMessage(String message);
    void displayTransientMessage(String message);

    void rumble(short controllerNumber, short lowFreqMotor, short highFreqMotor);
    void rumbleTriggers(short controllerNumber, short leftTrigger, short rightTrigger);

    void setHdrMode(boolean enabled, byte[] hdrMetadata);

    void setMotionEventState(short controllerNumber, byte motionType, short reportRateHz);

    void setControllerLED(short controllerNumber, byte r, byte g, byte b);

    void nativeCursor(boolean visible, boolean shapeChanged, int format, int x, int y,
                      int width, int height, int hotspotX, int hotspotY,
                      int shapeId, int scaleX, int scaleY, byte[] imageData);
}
