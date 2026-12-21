package dev.silverwall.programmablerobot.robos.docs;

/** Build-time check for bundled RobOS handbook pages, links, API signatures and Flow nodes. */
public final class RobOSDocumentationCheck {
    private RobOSDocumentationCheck() { }

    public static void main(String[] args) {
        if (args.length != 0) {
            throw new IllegalArgumentException("Usage: RobOSDocumentationCheck");
        }
        int pages = RobOSDocumentation.validate();
        System.out.println("ROBOS_DOCUMENTATION_OK pages=" + pages
                + " exportedApiMethods=" + RobOSDocumentation.exportedApiMethods().size());
    }
}
