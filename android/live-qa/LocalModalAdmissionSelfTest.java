package es.codeoverdose.gym;

public final class LocalModalAdmissionSelfTest {
    private static int checks;
    private static void require(boolean value) {
        if(!value)throw new AssertionError("Local modal admission self-test failed");
        checks++;
    }
    private static boolean geometry(int wrong) {
        return LocalModalAdmission.geometry(wrong!=0,wrong==1?2:1,wrong!=2,wrong!=3,wrong!=4,
                wrong==5?2:1,wrong!=6,wrong!=7,wrong!=8,wrong!=9,wrong!=10,wrong!=11,wrong!=12);
    }
    public static void main(String[] args) {
        for(LocalModalAdmission.Mode mode:LocalModalAdmission.Mode.values()){
            require(LocalModalAdmission.exactContent(mode,1,mode.title,1,mode.input,1,mode.confirm,1));
            require(mode.matchesTimer(mode.set,mode.duration));
            require(!mode.matchesTimer(mode.set+1,mode.duration));
            require(!mode.matchesTimer(mode.set,mode.duration+1));
            require(!LocalModalAdmission.exactContent(mode,2,mode.title,1,mode.input,1,mode.confirm,1));
            require(!LocalModalAdmission.exactContent(mode,1,"WRONG",1,mode.input,1,mode.confirm,1));
            require(!LocalModalAdmission.exactContent(mode,1,mode.title,2,mode.input,1,mode.confirm,1));
            require(!LocalModalAdmission.exactContent(mode,1,mode.title,1,"WRONG",1,mode.confirm,1));
            require(!LocalModalAdmission.exactContent(mode,1,mode.title,1,mode.input,2,mode.confirm,1));
            require(!LocalModalAdmission.exactContent(mode,1,mode.title,1,mode.input,1,"WRONG",1));
            require(!LocalModalAdmission.exactContent(mode,1,mode.title,1,mode.input,1,mode.confirm,0));
            require(!LocalModalAdmission.exactContent(mode,1,mode.title,1,mode.input,1,mode.confirm,2));
        }
        Object root=new Object(),token=new Object();
        require(LocalModalAdmission.sameNative(root,token,root,token));
        require(!LocalModalAdmission.sameNative(root,token,new Object(),token));
        require(!LocalModalAdmission.sameNative(root,token,root,new Object()));
        require(!LocalModalAdmission.sameNative(root,token,root,null));
        require(!LocalModalAdmission.sameNative(null,token,null,token));
        require(LocalModalAdmission.scope(true,true,true,true));
        for(int i=0;i<4;i++)require(!LocalModalAdmission.scope(i!=0,i!=1,i!=2,i!=3));
        require(geometry(-1));
        for(int i=0;i<13;i++)require(!geometry(i));
        require(!LocalModalAdmission.geometry(true,0,true,true,true,1,true,true,true,true,true,true,true));
        require(!LocalModalAdmission.geometry(true,1,true,true,true,0,true,true,true,true,true,true,true));
        System.out.println("Local modal admission self-test: "+checks+" checks passed");
    }
}
